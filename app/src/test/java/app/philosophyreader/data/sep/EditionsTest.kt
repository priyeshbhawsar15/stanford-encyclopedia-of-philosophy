package app.philosophyreader.data.sep

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class EditionsTest {
    @Test fun editionOfDate() {
        assertEquals("Fall 2026", Editions.of(LocalDate.of(2026, 11, 18)).label)
        assertEquals("Winter 2026", Editions.of(LocalDate.of(2026, 12, 2)).label)
        assertEquals("Winter 2025", Editions.of(LocalDate.of(2026, 2, 10)).label)
        assertEquals("spr2026", Editions.of(LocalDate.of(2026, 3, 1)).code)
        assertEquals("sum2026", Editions.of(LocalDate.of(2026, 7, 1)).code)
    }

    @Test fun nextEdition() {
        assertEquals("win2026", Editions.next(Editions.of(LocalDate.of(2026, 10, 1))).code)
        assertEquals("spr2027", Editions.next(Editions.of(LocalDate.of(2027, 1, 5))).code)
    }

    @Test fun citationFollowsSepFormat() {
        val c = Editions.citation(listOf("Karen Bennett", "Brian McLaughlin"), "Supervenience", "supervenience", LocalDate.of(2026, 11, 18))
        assertEquals(
            "Bennett, Karen and Brian McLaughlin, \"Supervenience\", The Stanford Encyclopedia of Philosophy (Fall 2026 Edition), " +
                "Edward N. Zalta & Uri Nodelman (eds.), URL = <https://plato.stanford.edu/archives/fall2026/entries/supervenience/>.",
            c,
        )
    }

    @Test fun archiveForVersionUsesEditionAfterRevisionOrLiveUrl() {
        val today = LocalDate.of(2026, 11, 18)
        assertEquals("https://plato.stanford.edu/archives/sum2026/entries/frege/", Editions.archiveForVersion("frege", "2026-04-02", today))
        assertEquals("https://plato.stanford.edu/entries/frege/", Editions.archiveForVersion("frege", "2026-10-02", today))
        assertEquals("https://plato.stanford.edu/entries/frege/", Editions.archiveForVersion("frege", null, today))
    }

    @Test fun previousEdition() {
        val fall = Editions.Edition(3, 2026)
        assertEquals("sum2026", Editions.previous(fall).code)
        assertEquals("win2025", Editions.previous(Editions.Edition(1, 2026)).code)
        assertEquals("fall2025", Editions.previous(Editions.Edition(0, 2025)).code)
        var e = fall
        repeat(4) { e = Editions.previous(e) }
        assertEquals("fall2025", e.code)
    }
}
