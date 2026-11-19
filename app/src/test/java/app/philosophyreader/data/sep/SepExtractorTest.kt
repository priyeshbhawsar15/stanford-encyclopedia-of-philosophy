package app.philosophyreader.data.sep

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SepExtractorTest {
    private fun res(path: String): String? =
        javaClass.classLoader!!.getResource(path)?.readText()

    private val synthetic by lazy { SepExtractor.extract(res("synthetic/entry.html")!!, "supervenience") }

    @Test fun metadata() {
        val e = synthetic
        assertEquals("Supervenience", e.title)
        assertEquals(listOf("Miriam Hale", "Ruth Okafor"), e.authors)
        assertEquals("2001-07-25", e.issued)
        assertEquals("2026-03-02", e.modified)
        assertTrue(e.pubInfo.startsWith("First published Wed Jul 25, 2001"))
        assertTrue(e.preview.startsWith("A set of properties A supervenes"))
    }

    @Test fun sectionsUseExistingIdsAndGenerateMissingOnes() {
        val ids = synthetic.sections.map { it.id }
        assertEquals(listOf("preamble", "Hist", "Early", "s-1-1-1", "Var", "bibliography", "other-resources", "related"), ids)
        assertEquals(listOf(1, 2, 3, 4, 2, 2, 2, 2), synthetic.sections.map { it.level })
        assertEquals("1.1 Early uses", synthetic.sections[2].title)
        assertTrue(synthetic.sections.all { it.words > 0 })
    }

    @Test fun articleIsWrappedInSectionsAndSanitised() {
        val doc = Jsoup.parse(synthetic.html)
        assertEquals(synthetic.sections.size, doc.select("[data-sec]").size)
        assertTrue(doc.select("script, [onclick]").isEmpty())
        assertTrue(doc.select("#header-wrapper, #toc, #academic-tools").isEmpty())
        assertTrue(doc.select("img[alt=Photo]").isEmpty())
        assertEquals("https://plato.stanford.edu/entries/supervenience/fig1.png", doc.selectFirst("img[alt=Figure 1]")!!.attr("src"))
        assertTrue(doc.text().contains("""\(A \to B\)"""))
    }

    @Test fun linksAreRewrittenIntoAppRoutes() {
        val doc = Jsoup.parse(synthetic.html)
        val note = doc.selectFirst("a[data-x=note]")!!
        assertEquals("note-1", note.attr("data-id"))
        assertEquals("1", note.text())
        assertFalse(note.parent()!!.text().contains("["))
        val entry = doc.select("a[data-x=entry]")
        assertEquals("physicalism", entry.first()!!.attr("data-slug"))
        assertTrue(entry.any { it.attr("data-slug") == "emergent-properties" && it.attr("data-frag") == "Bro" })
        assertTrue(entry.any { it.attr("data-slug") == "modality-varieties" })
        assertEquals("Bib", doc.selectFirst("a[data-x=anchor]")!!.attr("data-id"))
        assertEquals("appendix.html", doc.selectFirst("a[data-x=supp]")!!.attr("data-page"))
        assertEquals("https://example.org/moore", doc.selectFirst("a[data-x=ext]")!!.attr("data-href"))
        assertTrue(doc.select("a[href]").isEmpty())
    }

    @Test fun relatedEntriesAreListed() {
        assertEquals(listOf("physicalism" to "physicalism", "emergent-properties" to "properties: emergent"),
            synthetic.related.map { it.slug to it.title })
    }

    @Test fun notesAreExtractedWithoutBacklinks() {
        val notes = SepExtractor.extractNotes(res("synthetic/notes.html")!!, "supervenience")
        assertEquals(setOf("note-1", "note-2"), notes.keys)
        val n1 = Jsoup.parse(notes.getValue("note-1"))
        assertTrue(n1.text().startsWith("A note mentioning"))
        assertEquals("physicalism", n1.selectFirst("a[data-x=entry]")!!.attr("data-slug"))
    }

    @Test fun supplementPageExtraction() {
        val html = res("sep/supervenience-appendix.html")
        assumeTrue(html != null)
        val page = SepExtractor.extractPage(html!!, "supervenience", "appendix.html")
        assertTrue(page.title.isNotBlank())
        assertTrue(Jsoup.parse(page.html).text().length > 500)
    }

    @Test fun realEntriesProduceSectionsAndText() {
        for (slug in listOf("frege", "logic-modal", "kant-moral", "supervenience")) {
            val html = res("sep/$slug.html")
            assumeTrue(html != null)
            val e = SepExtractor.extract(html!!, slug)
            assertTrue("$slug title", e.title.isNotBlank())
            assertTrue("$slug authors", e.authors.isNotEmpty())
            assertTrue("$slug modified", e.modified!!.matches(Regex("""\d{4}-\d{2}-\d{2}""")))
            assertTrue("$slug sections ${e.sections.size}", e.sections.size >= 5)
            assertEquals("$slug unique ids", e.sections.size, e.sections.map { it.id }.toSet().size)
            val doc = Jsoup.parse(e.html)
            assertTrue(doc.select("script, a[href]").isEmpty())
            assertTrue("$slug words", e.sections.sumOf { it.words } > 3000)
        }
    }

    @Test fun realNotes() {
        val html = res("sep/frege-notes.html")
        assumeTrue(html != null)
        val notes = SepExtractor.extractNotes(html!!, "frege")
        assertTrue(notes.size > 5)
        assertTrue(Jsoup.parse(notes.getValue("note-1")).text().startsWith("Kreiser 1984"))
        val e = SepExtractor.extract(res("sep/frege.html")!!, "frege")
        assertTrue(e.hasNotes)
    }
}
