package app.philosophyreader.data.sep

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

class NotFoundException(url: String) : IOException("Not found: $url")

/** Keeps background requests to SEP at least [minGapMs] apart (robots.txt crawl-delay: 5). */
class SepRateLimiter(private val minGapMs: Long = 5_000, private val now: () -> Long = System::currentTimeMillis) {
    private val mutex = Mutex()
    private var last = 0L

    suspend fun <T> run(block: suspend () -> T): T = mutex.withLock {
        val wait = last + minGapMs - now()
        if (wait > 0) delay(wait)
        try { block() } finally { last = now() }
    }
}

class SepClient(
    private val http: OkHttpClient,
    private val limiter: SepRateLimiter,
    private val base: String = SEP_BASE,
) {
    suspend fun get(path: String, background: Boolean = false): String {
        val fetch: suspend () -> String = { fetch(base + path) }
        return if (background) limiter.run(fetch) else fetch()
    }

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) throw NotFoundException(url)
            if (!r.isSuccessful) throw IOException("HTTP ${r.code} for $url")
            r.body.string()
        }
    }

    suspend fun entry(slug: String, background: Boolean = false) = get("/entries/$slug/", background)
    suspend fun page(slug: String, page: String, background: Boolean = false) = get("/entries/$slug/$page", background)
    suspend fun search(query: String) = get("/search/searcher.py?query=" + URLEncoder.encode(query, "UTF-8"))
    suspend fun contents(background: Boolean = false) = get("/contents.html", background)
    suspend fun rss(background: Boolean = false) = get("/rss/sep.xml", background)
    /** What's New: the live page for the last three months, or an archived edition's frozen copy. */
    suspend fun whatsNew(editionCode: String? = null) = get(if (editionCode == null) "/new.html" else "/archives/$editionCode/new.html")

    /** Follows SEP's random redirect without fetching the target; returns the slug. */
    suspend fun randomSlug(): String = withContext(Dispatchers.IO) {
        val client = http.newBuilder().followRedirects(false).build()
        val req = Request.Builder().url("$base/cgi-bin/encyclopedia/random").header("User-Agent", USER_AGENT).build()
        client.newCall(req).execute().use { r ->
            val loc = r.header("Location") ?: throw IOException("No redirect from random (HTTP ${r.code})")
            Regex("""/entries/([a-z0-9-]+)/""").find(loc)?.groupValues?.get(1)
                ?: throw IOException("Unexpected random target $loc")
        }
    }

    companion object {
        const val USER_AGENT = "PhilosophyReader/1.0 (Android; personal reader)"
    }
}
