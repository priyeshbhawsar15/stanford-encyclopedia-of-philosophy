package app.philosophyreader.data.lookup

import app.philosophyreader.data.AppJson
import app.philosophyreader.data.db.AppDatabase
import app.philosophyreader.data.db.LookupCacheEntity
import app.philosophyreader.data.settings.KeyVault
import app.philosophyreader.data.settings.SettingsStore
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder

@Serializable
data class DictSense(val partOfSpeech: String, val definition: String, val examples: List<String> = emptyList())

@Serializable
data class DictResult(val term: String, val senses: List<DictSense>)

/** What we send to Claude: the term and its immediate context only, never the whole entry. */
data class ExplainRequest(
    val term: String,
    val paragraph: String,
    val sectionTitle: String,
    val entryTitle: String,
    val slug: String,
    val block: Int,
)

sealed interface ExplainEvent {
    data class Text(val delta: String) : ExplainEvent
    data class Done(val full: String, val cached: Boolean) : ExplainEvent
    data class Refused(val message: String) : ExplainEvent
}

class MissingApiKeyException : IOException("No API key")

/** Turns SDK/network failures into a sentence for the lookup sheet (most specific first). */
fun explainErrorMessage(e: Throwable): String = when (e) {
    is com.anthropic.errors.UnauthorizedException -> "Your API key was rejected. Check it in Settings."
    is com.anthropic.errors.PermissionDeniedException -> "This API key isn't allowed to use that model. Check the model in Settings."
    is com.anthropic.errors.NotFoundException -> "Model not found. Check the model name in Settings."
    is com.anthropic.errors.PaymentRequiredException -> "Your Anthropic account needs credit to continue."
    is com.anthropic.errors.RateLimitException -> "Too many requests right now. Try again in a minute."
    is com.anthropic.errors.OverloadedException, is com.anthropic.errors.ServiceUnavailableException,
    is com.anthropic.errors.InternalServerException -> "Claude is busy at the moment. Try again shortly."
    is com.anthropic.errors.BadRequestException -> "The request was rejected (${e.message?.take(120)})."
    is com.anthropic.errors.AnthropicIoException, is java.io.IOException -> "No connection. Explanations need internet the first time."
    else -> "Couldn't get an explanation (${e.javaClass.simpleName})."
}

class LookupRepository(
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val settings: SettingsStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    // --------------------------------------------------------- Wiktionary
    suspend fun define(term: String): DictResult {
        val key = "wikt:" + term.lowercase().trim()
        db.cache().get(key)?.let { return AppJson.decodeFromString(DictResult.serializer(), it.payload) }
        val candidates = listOf(term.trim(), term.trim().lowercase()).distinct()
        var result: DictResult? = null
        for (t in candidates) {
            result = fetchWiktionary(t) ?: continue
            break
        }
        val r = result ?: DictResult(term, emptyList())
        if (r.senses.isNotEmpty()) db.cache().put(LookupCacheEntity(key, "wiktionary", AppJson.encodeToString(DictResult.serializer(), r), now()))
        return r
    }

    private suspend fun fetchWiktionary(term: String): DictResult? = withContext(Dispatchers.IO) {
        val url = "https://en.wiktionary.org/api/rest_v1/page/definition/" +
            URLEncoder.encode(term.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val req = Request.Builder().url(url)
            .header("User-Agent", "PhilosophyReader/1.0 (Android; personal reader)")
            .header("Accept", "application/json")
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return@withContext null
            if (!r.isSuccessful) throw IOException("Wiktionary HTTP ${r.code}")
            parseWiktionary(term, r.body.string())
        }
    }

    // ---------------------------------------------------------- Claude
    suspend fun apiKey(): String = KeyVault.decrypt(settings.app().apiKeyEnc)

    suspend fun cachedExplanation(req: ExplainRequest): String? = db.cache().get(explainKey(req))?.payload

    /** Streams an in-context explanation; repeat lookups come from the cache. */
    fun explain(req: ExplainRequest): Flow<ExplainEvent> = flow {
        val key = explainKey(req)
        db.cache().get(key)?.let { emit(ExplainEvent.Done(it.payload, cached = true)); return@flow }
        val apiKey = apiKey()
        if (apiKey.isBlank()) throw MissingApiKeyException()
        val model = settings.app().model.ifBlank { "claude-opus-5-5" }
        val client = clientFor(apiKey)
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .addBeta("server-side-fallback-2026-07-01")
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
            .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
            .system(SYSTEM_PROMPT)
            .addUserMessage(userPrompt(req))
            .build()
        val sb = StringBuilder()
        var refused = false
        client.beta().messages().createStreaming(params).use { stream ->
            val it = stream.stream().iterator()
            while (it.hasNext()) {
                val ev = it.next()
                ev.contentBlockDelta().orElse(null)?.delta()?.text()?.orElse(null)?.text()?.let { t ->
                    sb.append(t); emit(ExplainEvent.Text(t))
                }
                ev.messageDelta().orElse(null)?.delta()?.stopReason()?.orElse(null)?.let { reason ->
                    if (reason.toString().equals("refusal", ignoreCase = true)) refused = true
                }
            }
        }
        if (refused && sb.isBlank()) {
            emit(ExplainEvent.Refused("Claude declined to explain this passage."))
            return@flow
        }
        val full = sb.toString().trim()
        if (full.isNotEmpty() && !refused) db.cache().put(LookupCacheEntity(key, "claude", full, now()))
        emit(ExplainEvent.Done(full, cached = false))
    }.flowOn(Dispatchers.IO)

    @Volatile private var cachedClient: Pair<String, AnthropicClient>? = null

    private fun clientFor(key: String): AnthropicClient {
        cachedClient?.let { (k, c) -> if (k == key) return c }
        val c = AnthropicOkHttpClient.builder().apiKey(key).build()
        cachedClient = key to c
        return c
    }

    companion object {
        fun explainKey(r: ExplainRequest) = "claude:${r.slug}:${r.block}:${r.term.lowercase().trim()}"

        val SYSTEM_PROMPT = """
            You help a reader who is working through a Stanford Encyclopedia of Philosophy entry and has hit a term they don't know.
            Explain what the term means in the passage they are reading, in plain language, for an intelligent non-specialist.
            Keep it short; the answer appears in a small panel over the text.

            Reply in exactly this plain-text format, with no other headings and no Markdown emphasis:

            In this passage
            Two to four sentences on what the term means here and why the author uses it.

            In general
            One sentence giving the general definition.

            Read next
            - Entry title | entry-slug
            (one to three SEP entries that would help, using the slug from plato.stanford.edu/entries/<slug>/ when you know it; omit this section if none fit)
        """.trimIndent()

        fun userPrompt(r: ExplainRequest) = buildString {
            append("Entry: ").append(r.entryTitle).append('\n')
            if (r.sectionTitle.isNotBlank()) append("Section: ").append(r.sectionTitle).append('\n')
            append("Term: ").append(r.term).append("\n\n")
            append("Passage:\n").append(r.paragraph)
        }

        /** Parses the Wiktionary REST definition JSON (English senses only). */
        fun parseWiktionary(term: String, json: String): DictResult {
            val root = AppJson.parseToJsonElement(json) as? kotlinx.serialization.json.JsonObject ?: return DictResult(term, emptyList())
            val en = root["en"] as? kotlinx.serialization.json.JsonArray ?: return DictResult(term, emptyList())
            val senses = mutableListOf<DictSense>()
            for (pos in en) {
                val o = pos as? kotlinx.serialization.json.JsonObject ?: continue
                val p = (o["partOfSpeech"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                val defs = o["definitions"] as? kotlinx.serialization.json.JsonArray ?: continue
                for (d in defs) {
                    val dobj = d as? kotlinx.serialization.json.JsonObject ?: continue
                    val html = (dobj["definition"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
                    val text = Jsoup.parse(html).text().trim()
                    if (text.isEmpty()) continue
                    val ex = (dobj["examples"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull {
                        (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { e -> Jsoup.parse(e).text().trim() }
                    }?.filter { it.isNotEmpty() }?.take(2) ?: emptyList()
                    senses += DictSense(p, text, ex)
                }
            }
            return DictResult(term, senses.take(12))
        }

        data class ReadNext(val title: String, val slug: String?)

        /** Splits the Explain answer into its three parts (tolerant of small format drift). */
        fun parseExplanation(text: String): Triple<String, String, List<ReadNext>> {
            val lines = text.lines()
            var section = "passage"
            val passage = StringBuilder(); val general = StringBuilder(); val next = mutableListOf<ReadNext>()
            for (raw in lines) {
                val line = raw.trim().trim('*', '#', ' ')
                when {
                    line.equals("In this passage", true) -> section = "passage"
                    line.equals("In general", true) -> section = "general"
                    line.equals("Read next", true) -> section = "next"
                    line.isEmpty() -> {}
                    section == "next" -> {
                        val item = line.removePrefix("-").removePrefix("•").trim()
                        val parts = item.split("|").map { it.trim() }
                        val slug = parts.getOrNull(1)?.takeIf { Regex("^[a-z0-9-]+$").matches(it) }
                        if (parts[0].isNotEmpty()) next += ReadNext(parts[0], slug)
                    }
                    section == "general" -> general.append(if (general.isEmpty()) "" else " ").append(line)
                    else -> passage.append(if (passage.isEmpty()) "" else " ").append(line)
                }
            }
            return Triple(passage.toString(), general.toString(), next.take(3))
        }
    }
}
