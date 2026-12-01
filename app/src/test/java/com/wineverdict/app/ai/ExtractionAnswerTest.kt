package com.wineverdict.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The answer's labelled block, read as fields.
 *
 * The case this was built for is the 2023 Viognier's lookup: MATCH: no, an empty NOTE, and the rest
 * of the block under it. The reader ran NOTE on to TAGS, so the labels in between became the note,
 * and the bottle page showed "ABV:" / "DRINK:" / "GRAPES:" as its reference notes.
 */
class ExtractionAnswerTest {

    private val viognier = """
        MATCH: no
        NOTE:
        ABV:
        DRINK:
        COUNTRY:
        REGION:
        APPELLATION:
        GRAPES:
        TAGS:
        SOURCES: https://static1.squarespace.com/a https://www.cellartracker.com/b
        CAVEAT: The provided tech sheet for Prospice Viognier describes fruit sourced from the Willamette Valley, which is a different wine than the Gamache Vineyard bottling, and no other source provides descriptive details for the requested wine.
    """.trimIndent()

    @Test
    fun anEmptyNoteFollowedByLabelsIsEmpty() {
        assertEquals("", ExtractionAnswer.note(viognier))
    }

    @Test
    fun theBlockOfLabelsIsNamedAsOne() {
        assertTrue(
            ExtractionAnswer.isFieldBlock("ABV:\nDRINK:\nCOUNTRY:\nREGION:\nAPPELLATION:\nGRAPES:")
        )
        assertTrue(ExtractionAnswer.isFieldBlock("ABV:\nDRINK:"))
    }

    @Test
    fun aNoteEndsAtTheNextLabelOfTheWholeBlock() {
        val answer = """
            MATCH: yes
            NOTE: A savory nose of pipe tobacco, wet stone and boysenberry. The palate is
            medium-bodied and long, with a mineral finish.
            ABV: 14.1
            COUNTRY: United States
            TAGS: savory, mineral
            SOURCES: https://www.cellartracker.com/b
            CAVEAT:
        """.trimIndent()

        // The sentence the prompt asked for runs past the wrap, and the wrap stays a line break:
        // what matters is that the answer's labels underneath are not swallowed into the note.
        assertEquals(
            "A savory nose of pipe tobacco, wet stone and boysenberry. The palate is\n" +
                "medium-bodied and long, with a mineral finish.",
            ExtractionAnswer.note(answer)
        )
    }

    @Test
    fun theLabelsUnderANoteDoNotBecomePartOfIt() {
        val answer = "MATCH: yes\nNOTE: Peach and honeycomb.\nDRINK: 2026-2031\nGRAPES: Viognier"

        assertEquals("Peach and honeycomb.", ExtractionAnswer.note(answer))
    }

    @Test
    fun anAnswerAboutAnotherWineHasNoNote() {
        val answer = "MATCH: no\nNOTE: The 2021 vintage tastes of peach and honeycomb.\nCAVEAT: 2021."

        assertEquals("", ExtractionAnswer.note(answer))
    }

    @Test
    fun proseIsNotAFieldBlock() {
        assertFalse(
            ExtractionAnswer.isFieldBlock(
                "Aromas: blackberry and cedar, with a firm tannic spine and a long finish."
            )
        )
        assertFalse(
            ExtractionAnswer.isFieldBlock(
                "ABV:\nThe nose is savory, with pipe tobacco and wet stone across the palate."
            )
        )
        assertFalse(ExtractionAnswer.isFieldBlock("ABV:"))
    }
}
