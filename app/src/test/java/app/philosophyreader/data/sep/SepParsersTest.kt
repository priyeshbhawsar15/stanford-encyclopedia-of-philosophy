package app.philosophyreader.data.sep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SepParsersTest {
    private fun res(path: String): String? = javaClass.classLoader!!.getResource(path)?.readText()

    @Test fun searchResultsSynthetic() {
        val html = """
            <div class="result_listing"><div class="result_title"><a class=l href="https://plato.stanford.edu/search/r?entry=/entries/supervenience/&page=1"><b>Supervenience</b></a></div>
            <div class="result_snippet">The <b>supervenience</b> relation...</div><div class="result_author">M. Hale and R. Okafor</div></div>
            <div class="result_listing"><div class="result_title"><a class=l href="https://plato.stanford.edu/search/r?entry=/entries/supervenience-ethics/&page=1">Supervenience in Ethics</a></div>
            <div class="result_snippet">Ethics</div></div>
        """
        val r = SepParsers.searchResults(html)
        assertEquals(listOf("supervenience", "supervenience-ethics"), r.map { it.slug })
        assertEquals("Supervenience", r[0].title)
        assertEquals("The supervenience relation...", r[0].snippet)
        assertEquals("M. Hale and R. Okafor", r[0].authors)
        assertEquals(listOf(0..12), r[0].titleHits)
        assertEquals(listOf(4..16), r[0].snippetHits)
        assertEquals(emptyList<IntRange>(), r[1].titleHits)
    }

    @Test fun searchHighlightsKeepOffsetsAcrossWhitespaceAndEllipses() {
        val html = """<div class="result_listing"><div class="result_title"><a class=l href="https://plato.stanford.edu/search/r?entry=/entries/freewill/&page=1"><b>Free</b> <b>Will</b>
            </a></div><div class="result_snippet">
            Twentieth Century

            2. The Nature of <b>Free</b> <b>Will</b>
               2.2 The<b>...</b>
            3. Do We Have <b>Free</b>  <b>Will</b>?</div></div>"""
        val r = SepParsers.searchResults(html).single()
        assertEquals("Free Will", r.title)
        assertEquals(listOf(0..3, 5..8), r.titleHits)
        assertEquals("Twentieth Century 2. The Nature of Free Will 2.2 The… 3. Do We Have Free Will?", r.snippet)
        assertEquals(listOf("Free", "Will", "Free", "Will"), r.snippetHits.map { r.snippet.substring(it) })
    }

    @Test fun whatsNewReal() {
        for ((file, min) in listOf("sep/new.html" to 60, "sep/new-archive.html" to 60)) {
            val html = res(file); assumeTrue(html != null)
            val n = SepParsers.whatsNew(html!!)
            assertTrue("$file: ${n.size}", n.size >= min)
            assertTrue(n.all { it.slug.isNotBlank() && it.title.isNotBlank() && it.authors.isNotBlank() })
        }
    }

    @Test fun searchHighlightsReal() {
        val html = res("sep/search-freewill.html"); assumeTrue(html != null)
        val r = SepParsers.searchResults(html!!)
        assertEquals("freewill", r[0].slug)
        assertEquals(listOf("Free", "Will"), r[0].titleHits.map { r[0].title.substring(it) })
        assertTrue(r.all { res -> res.snippetHits.all { res.snippet.substring(it).let { t -> t.equals("free", true) || t.equals("will", true) || t.startsWith("free", true) || t.startsWith("will", true) } } })
        assertTrue(r.sumOf { it.snippetHits.size } > 10)
    }

    @Test fun whatsNew() {
        val html = """<div id="content"><ul>
            <li> <a href="entries/history/"><strong>Philosophy of History and Historiography</strong></a> (Jouni-Matti Kuukkanen) [NEW: <em>November 18, 2026</em>]</li>
            <li> <a href="entries/special-obligations/"><strong>Special Obligations</strong></a> (Diane Jeske and J&ouml;rg L&ouml;schke) [REVISED: <em>November 3, 2026</em>]<div class="small">Changes to: Main text, Bibliography</div></li>
            <li> <a href="entries/lakatos/"><strong>Imre Lakatos</strong></a> (Alan Musgrave and Charles Pigden) [REVISED: <em>June 19, 2026</em>]<div class="small">Changes are prior to June 21, 2026 (Bibliography) and are available in Summer 2026 Edition.</div></li>
            <li><a href="mirrors.html">Info about mirror sites</a></li></ul></div>"""
        val n = SepParsers.whatsNew(html)
        assertEquals(3, n.size)
        assertEquals("Bibliography", n[2].changes)
        assertEquals(NewsItem("history", "Philosophy of History and Historiography", "Jouni-Matti Kuukkanen", RssKind.NEW, java.time.LocalDate.of(2026, 11, 18), null), n[0])
        assertEquals("Diane Jeske and Jörg Löschke", n[1].authors)
        assertEquals(RssKind.REVISED, n[1].kind)
        assertEquals(java.time.LocalDate.of(2026, 11, 3), n[1].date)
        assertEquals("Main text, Bibliography", n[1].changes)
    }

    @Test fun searchResultsReal() {
        val html = res("sep/search-supervenience.html"); assumeTrue(html != null)
        val r = SepParsers.searchResults(html!!)
        assertTrue(r.size >= 5)
        assertEquals("supervenience", r[0].slug)
        assertEquals("Brian McLaughlin and Karen Bennett", r[0].authors)
    }

    @Test fun contentsSynthetic() {
        val html = """<ul><li> <a href="entries/abduction/"><strong>abduction</strong></a> (Igor Douven) </li>
            <li> brain death &mdash; see <a href="entries/death-definition/">death: definition of </a> </li></ul>"""
        val c = SepParsers.contents(html)
        assertEquals(ContentsItem("abduction", "abduction", alias = false), c[0])
        assertEquals(ContentsItem("death-definition", "brain death", alias = true), c[1])
    }

    @Test fun contentsReal() {
        val html = res("sep/contents.html"); assumeTrue(html != null)
        val c = SepParsers.contents(html!!)
        assertTrue(c.count { !it.alias } > 1700)
        assertTrue(c.any { it.slug == "frege" && !it.alias })
    }

    @Test fun rssSynthetic() {
        val xml = """<rss><channel><item><title>Special Obligations</title>
            <link>https://plato.stanford.edu/entries/special-obligations/</link>
            <description>[Revised entry by Diane Jeske on November 18, 2026.
            Changes to: Main text, Bibliography]
             Special obligations are obligations...</description>
            <dc:creator>Diane Jeske</dc:creator><pubDate>Wed, 18 Nov 2026 01:10:16 -0800</pubDate></item>
            <item><title>Abilities</title><link>https://plato.stanford.edu/entries/abilities/</link>
            <description>[New Entry by John Maier on November 2, 2026.] An ability is...</description>
            <pubDate>Mon, 02 Nov 2026 10:00:00 -0800</pubDate></item></channel></rss>"""
        val items = SepParsers.rss(xml)
        assertEquals("special-obligations", items[0].slug)
        assertEquals(RssKind.REVISED, items[0].kind)
        assertEquals("Main text, Bibliography", items[0].changes)
        assertEquals("Special obligations are obligations...", items[0].summary)
        assertEquals(RssKind.NEW, items[1].kind)
        assertTrue(items[0].pubDateMillis > items[1].pubDateMillis)
    }

    @Test fun rssReal() {
        val xml = res("sep/rss.xml"); assumeTrue(xml != null)
        val items = SepParsers.rss(xml!!)
        assertTrue(items.isNotEmpty())
        assertTrue(items.all { it.slug.isNotBlank() && it.pubDateMillis > 0 })
    }
}
