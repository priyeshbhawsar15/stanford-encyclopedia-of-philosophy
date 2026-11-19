package app.philosophyreader.data.sep

import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

const val SEP_BASE = "https://plato.stanford.edu"

@Serializable
data class SectionInfo(val id: String, val title: String, val level: Int, val words: Int)

@Serializable
data class EntryRef(val slug: String, val title: String)

data class ExtractedEntry(
    val slug: String,
    val title: String,
    val authors: List<String>,
    val issued: String?,
    val modified: String?,
    val pubInfo: String,
    val preview: String,
    val html: String,
    val sections: List<SectionInfo>,
    val related: List<EntryRef>,
    val hasNotes: Boolean,
)

data class ExtractedPage(val title: String, val html: String)

/**
 * Turns an SEP entry page into the reader's article HTML.
 *
 * Output shape: a header, then one `<section data-sec=ID data-level=N>` per heading
 * (plus `preamble`, `bibliography`, `other-resources`, `related`). Every link is
 * rewritten into `<a class="x" data-x="entry|note|anchor|supp|main|ext" ...>` with
 * no `href`, so the reader decides what a tap does.
 */
object SepExtractor {

    fun extract(html: String, slug: String): ExtractedEntry {
        val doc = Jsoup.parse(html, entryUrl(slug))
        val title = meta(doc, "citation_title") ?: doc.selectFirst("#aueditable h1")?.text().orEmpty()
        val authors = doc.select("meta[name=citation_author]").map { flipName(it.attr("content")) }
        val issued = meta(doc, "DCTERMS.issued")
        val modified = meta(doc, "DCTERMS.modified")
        val root = doc.selectFirst("#aueditable") ?: doc.body()
        val pubInfo = root.selectFirst("#pubinfo")?.text().orEmpty()
        val hasNotes = root.select("a[href]").any { it.attr("href").startsWith("notes.html") }

        val out = Document.createShell("")
        val body = out.body()
        val header = body.appendElement("header").addClass("entry-head")
        header.appendElement("h1").text(title)
        if (authors.isNotEmpty()) header.appendElement("p").addClass("byline").text(joinAuthors(authors))
        if (pubInfo.isNotBlank()) header.appendElement("p").addClass("pub").text(pubInfo)

        val sections = mutableListOf<SectionInfo>()
        val usedIds = mutableSetOf<String>()

        root.selectFirst("#preamble")?.let { pre ->
            val sec = body.appendElement("section").attr("data-sec", "preamble").attr("data-level", "1")
            pre.children().forEach { sec.appendChild(it.clone()) }
            sections += SectionInfo("preamble", "Preamble", 1, 0)
            usedIds += "preamble"
        }

        root.selectFirst("#main-text")?.let { main ->
            var current: Element? = null
            for (node in main.childNodes()) {
                val el = node as? Element
                val level = el?.let { headingLevel(it) } ?: 0
                if (level > 0) {
                    val id = uniqueId(headingId(el!!), usedIds)
                    val heading = el.clone().also { h ->
                        h.select("a[id], a[name]").forEach { a -> a.removeAttr("id").removeAttr("name") }
                        h.attr("id", id)
                    }
                    current = body.appendElement("section").attr("data-sec", id).attr("data-level", "$level")
                    current.appendChild(heading)
                    sections += SectionInfo(id, el.text().trim(), level, 0)
                } else {
                    if (current == null) {
                        if (node is TextNode && node.isBlank) continue
                        current = body.appendElement("section").attr("data-sec", "intro").attr("data-level", "2")
                        sections += SectionInfo(uniqueId("intro", usedIds), "Introduction", 2, 0)
                    }
                    current.appendChild(node.clone())
                }
            }
        }

        fun tail(sourceId: String, secId: String, label: String) {
            val src = root.selectFirst("#$sourceId") ?: return
            val det = body.appendElement("details").addClass("tail").attr("data-sec", secId).attr("data-level", "2")
            det.appendElement("summary").attr("id", secId).text(label)
            src.children().filter { headingLevel(it) == 0 }.forEach { det.appendChild(it.clone()) }
            sections += SectionInfo(uniqueId(secId, usedIds), label, 2, 0)
        }
        tail("bibliography", "bibliography", "Bibliography")
        tail("other-internet-resources", "other-resources", "Other Internet Resources")
        tail("related-entries", "related", "Related Entries")

        // Anchors inside the bibliography etc. (e.g. <a id="Bib">) keep working as jump targets.
        root.select("#bibliography h2 a[id], #related-entries h2 a[id]").forEach { a ->
            val target = if (a.closest("#bibliography") != null) "bibliography" else "related"
            body.selectFirst("summary#$target")?.let { s -> s.attr("data-alias", a.id()) }
        }

        val related = root.select("#related-entries a[href]").mapNotNull { a ->
            parseEntryHref(a.attr("href"))?.let { EntryRef(it.first, a.text().trim()) }
        }.distinctBy { it.slug }

        clean(body, slug)

        val wordsBySec = body.select("[data-sec]").associate { it.attr("data-sec") to countWords(it.text()) }
        val sized = sections.map { it.copy(words = maxOf(1, wordsBySec[it.id] ?: 0)) }
        val preview = body.selectFirst("section[data-sec=preamble] p, section p")?.text().orEmpty()

        return ExtractedEntry(
            slug = slug, title = title, authors = authors, issued = issued, modified = modified,
            pubInfo = pubInfo, preview = preview, html = body.html(), sections = sized,
            related = related, hasNotes = hasNotes,
        )
    }

    /** notes.html → map of `note-N` to cleaned inner HTML (back-link removed). */
    fun extractNotes(html: String, slug: String): Map<String, String> {
        val doc = Jsoup.parse(html, "${entryUrl(slug)}notes.html")
        return doc.select("div[id^=note-]").associate { div ->
            val copy = div.clone()
            copy.select("a[href^=index.html#ref-]").forEach { it.remove() }
            clean(copy, slug)
            div.id() to copy.html().trim()
        }
    }

    /** A same-entry page such as `supplement1.html` or `appendix.html`. */
    fun extractPage(html: String, slug: String, page: String): ExtractedPage {
        val doc = Jsoup.parse(html, entryUrl(slug) + page)
        val root = (doc.selectFirst("#aueditable") ?: doc.body()).clone()
        val title = root.selectFirst("h1, h2, h3")?.text()?.trim().orEmpty()
            .ifBlank { doc.title().substringBefore("(").trim() }
        clean(root, slug)
        return ExtractedPage(title, root.html())
    }

    fun entryUrl(slug: String) = "$SEP_BASE/entries/$slug/"

    // ---------------------------------------------------------------- helpers

    private fun meta(doc: Document, name: String): String? =
        doc.selectFirst("meta[name=$name]")?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }

    /** "Zalta, Edward N." → "Edward N. Zalta". */
    internal fun flipName(raw: String): String {
        val parts = raw.split(",", limit = 2).map { it.trim() }
        return if (parts.size == 2 && parts[1].isNotEmpty()) "${parts[1]} ${parts[0]}" else raw.trim()
    }

    fun joinAuthors(a: List<String>): String = when (a.size) {
        0 -> ""
        1 -> a[0]
        2 -> "${a[0]} and ${a[1]}"
        else -> a.dropLast(1).joinToString(", ") + ", and " + a.last()
    }

    private fun headingLevel(el: Element): Int = when (el.tagName()) {
        "h2" -> 2; "h3" -> 3; "h4" -> 4; else -> 0
    }

    private fun headingId(h: Element): String {
        h.id().takeIf { it.isNotBlank() }?.let { return it }
        h.selectFirst("a[id]")?.id()?.takeIf { it.isNotBlank() }?.let { return it }
        h.selectFirst("a[name]")?.attr("name")?.takeIf { it.isNotBlank() }?.let { return it }
        val text = h.text().trim()
        val num = Regex("""^(\d+(?:\.\d+)*)""").find(text)?.groupValues?.get(1)
        return if (num != null) "s-" + num.replace('.', '-')
        else "s-" + text.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40)
    }

    private fun uniqueId(base: String, used: MutableSet<String>): String {
        var id = base.ifBlank { "s" }
        var n = 2
        while (!used.add(id)) id = "$base-${n++}"
        return id
    }

    fun countWords(text: String): Int = text.split(Regex("""\s+""")).count { it.isNotBlank() }

    private val dropSelectors = "script, style, noscript, iframe, object, embed, form, input, button, link, meta, #toc"

    /** Strips active content and rewrites links/images. Mutates [root]. */
    private fun clean(root: Element, slug: String) {
        root.select(dropSelectors).remove()
        root.allElements.forEach { el ->
            el.attributes().asList().map { it.key }.forEach { k ->
                if (k.startsWith("on") || k == "style" && el.tagName() !in setOf("td", "th", "table", "span")) el.removeAttr(k)
            }
        }
        root.select("img[src]").forEach { img ->
            img.attr("src", resolve(slug, img.attr("src")))
            img.attr("loading", "lazy")
        }
        // "[<a>1</a>]" inside <sup> → just the marker.
        root.select("sup").forEach { sup ->
            val a = sup.selectFirst("a[href*=notes.html#note-]") ?: return@forEach
            sup.empty().appendChild(a)
        }
        root.select("a").forEach { a -> rewriteLink(a, slug) }
    }

    private fun rewriteLink(a: Element, slug: String) {
        val href = a.attr("href").trim()
        a.removeAttr("href"); a.removeAttr("target"); a.removeAttr("id"); a.removeAttr("name")
        if (href.isEmpty()) {
            if (a.childNodeSize() == 0) a.remove() else a.unwrap()
            return
        }
        a.addClass("x")
        val noteMatch = Regex("""^notes\.html#(note-\d+)""").find(href)
        when {
            noteMatch != null -> {
                a.removeClass("x").addClass("fn").attr("data-x", "note").attr("data-id", noteMatch.groupValues[1])
            }
            href.startsWith("#") -> a.attr("data-x", "anchor").attr("data-id", href.drop(1))
            href.startsWith("index.html") || href == "./" -> {
                a.attr("data-x", "main").attr("data-id", href.substringAfter('#', ""))
            }
            href.startsWith("mailto:") -> a.attr("data-x", "ext").attr("data-href", href)
            else -> {
                val entry = parseEntryHref(href)
                if (entry != null) {
                    a.attr("data-x", "entry").attr("data-slug", entry.first)
                    if (entry.second.isNotEmpty()) a.attr("data-frag", entry.second)
                } else if (Regex("""^[\w.-]+\.html(#.*)?$""").matches(href)) {
                    a.attr("data-x", "supp").attr("data-page", href.substringBefore('#'))
                    href.substringAfter('#', "").takeIf { it.isNotEmpty() }?.let { a.attr("data-frag", it) }
                } else {
                    a.attr("data-x", "ext").attr("data-href", resolve(slug, href))
                }
            }
        }
    }

    /** Returns (slug, fragment) for links to another SEP entry's main page. */
    fun parseEntryHref(href: String): Pair<String, String>? {
        val m = Regex("""^(?:(?:https?://plato\.stanford\.edu)?/entries/|\.\./)([a-z0-9][a-z0-9-]*)/(?:index\.html)?(?:#(.*))?$""")
            .find(href.trim()) ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }

    private fun resolve(slug: String, href: String): String = when {
        href.startsWith("http://") || href.startsWith("https://") -> href
        href.startsWith("//") -> "https:$href"
        href.startsWith("/") -> SEP_BASE + href
        else -> runCatching { java.net.URI(entryUrl(slug)).resolve(href).toString() }.getOrDefault(href)
    }
}
