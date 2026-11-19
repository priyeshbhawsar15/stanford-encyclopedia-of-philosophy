package app.philosophyreader.data.sep

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A search hit. [titleHits]/[snippetHits] are the character ranges SEP marks in bold (the query terms). */
data class SearchResult(
    val slug: String,
    val title: String,
    val snippet: String,
    val authors: String,
    val titleHits: List<IntRange> = emptyList(),
    val snippetHits: List<IntRange> = emptyList(),
)

/** Plain text with highlighted ranges. */
data class Marked(val text: String, val hits: List<IntRange>)

/** One line of SEP's "What's New" list (new.html, or an archived edition's copy of it). */
data class NewsItem(
    val slug: String,
    val title: String,
    val authors: String,
    val kind: RssKind,
    val date: LocalDate,
    val changes: String?,
)

data class ContentsItem(val slug: String, val title: String, val alias: Boolean)

enum class RssKind { NEW, REVISED, OTHER }

data class RssItem(
    val slug: String,
    val title: String,
    val kind: RssKind,
    val authors: String,
    val changes: String?,
    val summary: String,
    val pubDateMillis: Long,
)

/** Parsers for SEP's non-entry pages. Only derived metadata is kept from these. */
object SepParsers {

    fun searchResults(html: String): List<SearchResult> =
        Jsoup.parse(html).select(".result_listing").mapNotNull { r ->
            val a = r.selectFirst(".result_title a") ?: return@mapNotNull null
            val slug = Regex("""entry=/entries/([a-z0-9-]+)/""").find(a.attr("href"))?.groupValues?.get(1)
                ?: return@mapNotNull null
            val title = marked(a)
            val snippet = r.selectFirst(".result_snippet")?.let(::marked) ?: Marked("", emptyList())
            SearchResult(
                slug = slug,
                title = title.text,
                snippet = snippet.text,
                authors = r.selectFirst(".result_author")?.text()?.trim().orEmpty(),
                titleHits = title.hits,
                snippetHits = snippet.hits,
            )
        }.distinctBy { it.slug }

    /**
     * Text of [el] with whitespace collapsed, remembering where SEP put `<b>` (its query-term
     * highlighting). A bold "..." is SEP's ellipsis between fragments, not a hit.
     */
    fun marked(el: Element): Marked {
        val out = StringBuilder()
        val hits = mutableListOf<IntRange>()
        fun append(text: String) {
            for (ch in text) {
                if (ch.isWhitespace()) {
                    if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
                } else out.append(ch)
            }
        }
        fun walk(e: Element) {
            for (n in e.childNodes()) when {
                n is TextNode -> append(n.text())
                n is Element && (n.normalName() == "b" || n.normalName() == "strong") -> {
                    val t = n.text()
                    if (t.trim().trim('.', '…').isEmpty()) { append("…"); continue }
                    val lead = t.takeWhile { it.isWhitespace() }
                    append(lead)
                    val start = out.length
                    append(t.trim())
                    if (out.length > start) hits += start until out.length
                    append(t.substring(lead.length + t.trim().length))
                }
                n is Element -> walk(n)
            }
        }
        walk(el)
        // Trim, shifting ranges to match.
        val lead = out.takeWhile { it == ' ' }.length
        val text = out.toString().trim()
        val shifted = hits.map { (it.first - lead)..(it.last - lead) }.filter { it.first >= 0 && it.last < text.length }
        return Marked(text, shifted)
    }

    /** "Changes to: Main text, Bibliography", or in archived lists "Changes are prior to June 21, 2026 (Main text) and are…". */
    private fun changedParts(note: String): String? {
        val t = note.trim()
        val parts = if (t.startsWith("Changes to:")) t.removePrefix("Changes to:")
        else Regex("""\(([^()]*)\)""").find(t)?.groupValues?.get(1) ?: t
        return parts.trim().trimEnd('.').ifBlank { null }
    }

    private val newsDate = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH)

    /** Parses SEP's What's New page: `<li><a href="entries/x/"><strong>Title</strong></a> (Authors) [NEW: <em>date</em>]`. */
    fun whatsNew(html: String): List<NewsItem> =
        Jsoup.parse(html).select("li").mapNotNull { li ->
            val a = li.selectFirst("a[href*=entries/]") ?: return@mapNotNull null
            val slug = Regex("""entries/([a-z0-9-]+)/""").find(a.attr("href"))?.groupValues?.get(1) ?: return@mapNotNull null
            val text = li.text().replace(Regex("""\s+"""), " ")
            val m = Regex("""\[\s*(NEW|REVISED)\s*:\s*([A-Za-z]+ \d{1,2}, \d{4})\s*]""", RegexOption.IGNORE_CASE).find(text)
                ?: return@mapNotNull null
            val date = runCatching { LocalDate.parse(m.groupValues[2], newsDate) }.getOrNull() ?: return@mapNotNull null
            val before = text.substring(0, m.range.first)
            val title = a.text().trim()
            val authors = Regex("""\(([^()]*)\)\s*$""").find(before.substringAfter(title, before).trim())?.groupValues?.get(1)?.trim().orEmpty()
            NewsItem(
                slug = slug,
                title = title,
                authors = authors,
                kind = if (m.groupValues[1].equals("NEW", true)) RssKind.NEW else RssKind.REVISED,
                date = date,
                changes = li.selectFirst(".small")?.text()?.let(::changedParts),
            )
        }.distinctBy { Triple(it.slug, it.kind, it.date) }

    fun contents(html: String): List<ContentsItem> =
        Jsoup.parse(html).select("li").mapNotNull { li ->
            val a = li.selectFirst("a[href^=entries/]") ?: return@mapNotNull null
            val slug = Regex("""^entries/([a-z0-9-]+)/""").find(a.attr("href"))?.groupValues?.get(1)
                ?: return@mapNotNull null
            val strong = a.selectFirst("strong")
            if (strong != null) ContentsItem(slug, strong.text().trim(), alias = false)
            else {
                val label = li.ownText().substringBefore("—").substringBefore(" see").trim().trimEnd('—', '-', ' ')
                if (label.isEmpty()) null else ContentsItem(slug, label, alias = true)
            }
        }.distinct()

    private val rfc1123 = DateTimeFormatter.RFC_1123_DATE_TIME

    fun rss(xml: String): List<RssItem> =
        Jsoup.parse(xml, "", Parser.xmlParser()).select("item").mapNotNull { item ->
            val link = item.selectFirst("link")?.text()?.trim().orEmpty()
            val slug = SepExtractor.parseEntryHref(link)?.first ?: return@mapNotNull null
            val desc = item.selectFirst("description")?.text()?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()
            val bracket = Regex("""^\[(.*?)]\s*(.*)$""").find(desc)
            val head = bracket?.groupValues?.get(1).orEmpty()
            val kind = when {
                head.startsWith("Revised", ignoreCase = true) -> RssKind.REVISED
                head.startsWith("New", ignoreCase = true) -> RssKind.NEW
                else -> RssKind.OTHER
            }
            val date = item.selectFirst("pubDate")?.text()?.trim()
            RssItem(
                slug = slug,
                title = item.selectFirst("title")?.text()?.trim().orEmpty(),
                kind = kind,
                authors = item.selectFirst("dc|creator")?.text()?.trim()
                    ?: Regex("""by (.+?) on """).find(head)?.groupValues?.get(1).orEmpty(),
                changes = Regex("""Changes to:\s*(.+)$""").find(head)?.groupValues?.get(1)?.trim()?.trimEnd('.'),
                summary = bracket?.groupValues?.get(2)?.trim() ?: desc,
                pubDateMillis = date?.let { runCatching { ZonedDateTime.parse(it, rfc1123).toInstant().toEpochMilli() }.getOrNull() } ?: 0L,
            )
        }
}
