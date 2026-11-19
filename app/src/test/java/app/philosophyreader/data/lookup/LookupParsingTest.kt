package app.philosophyreader.data.lookup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookupParsingTest {
    @Test fun wiktionaryEnglishSensesOnlyWithHtmlStripped() {
        val json = """{"en":[{"partOfSpeech":"Verb","language":"English","definitions":[
            {"definition":"(<i>philosophy</i>) To be <a href=\"/wiki/dependent\">dependent</a> on a base.","examples":["<b>Mental</b> properties supervene."]},
            {"definition":""}]}],
            "fr":[{"partOfSpeech":"Verbe","definitions":[{"definition":"survenir"}]}]}"""
        val r = LookupRepository.parseWiktionary("supervene", json)
        assertEquals(1, r.senses.size)
        assertEquals("Verb", r.senses[0].partOfSpeech)
        assertEquals("(philosophy) To be dependent on a base.", r.senses[0].definition)
        assertEquals(listOf("Mental properties supervene."), r.senses[0].examples)
    }

    @Test fun wiktionaryWithoutEnglishIsEmpty() {
        assertTrue(LookupRepository.parseWiktionary("x", """{"de":[]}""").senses.isEmpty())
    }

    @Test fun explanationIsSplitIntoParts() {
        val text = """
            In this passage
            Here "supervenience" names a dependence relation.
            It is weaker than identity.

            In general
            A relation of covariation between two sets of properties.

            Read next
            - Physicalism | physicalism
            - Emergent Properties | properties-emergent
            - Something without a slug
        """.trimIndent()
        val (passage, general, next) = LookupRepository.parseExplanation(text)
        assertEquals("Here \"supervenience\" names a dependence relation. It is weaker than identity.", passage)
        assertEquals("A relation of covariation between two sets of properties.", general)
        assertEquals(listOf("physicalism", "properties-emergent", null), next.map { it.slug })
        assertEquals("Something without a slug", next[2].title)
    }

    @Test fun explainKeyIsPerEntryParagraphAndTerm() {
        val r = ExplainRequest("Supervenience ", "p", "s", "t", "supervenience", 12)
        assertEquals("claude:supervenience:12:supervenience", LookupRepository.explainKey(r))
    }
}
