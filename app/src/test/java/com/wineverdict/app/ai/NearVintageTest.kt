package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second pass on a wine whose own year has no pages.
 *
 * A tech sheet is published per vintage, and the newest is often the one nobody has published yet:
 * the 2020 Artesa Tempranillo had none, while its 2016 and 2017 sheets printed the ABV, the place
 * and the grapes. The lookup asks again without the year, and the answer has to say which year it
 * read so neither the card nor the record passes a 2017 sheet off as this bottle's.
 */
class NearVintageTest {

    private val artesa = Wine(producer = "Artesa", name = "Tempranillo", vintage = 2020)

    @Test
    fun theYearIsWhatIsLeftOutOfTheSecondQuery() {
        val query = ProducerLookup.nearQuery(artesa)
        assertEquals("Artesa Tempranillo tech sheet", query)
        assertFalse(query, query.contains("2020"))
    }

    @Test
    fun anAnswerWithNoNameAsksForTheProducerAlone() {
        val unnamed = Wine(producer = "Artesa", name = "", vintage = 2020)
        assertEquals("Artesa tech sheet", ProducerLookup.nearQuery(unnamed))
    }

    /**
     * The empty NOTE is not the next line of the block. Before VINTAGE was one of the prompt's
     * labels, "NOTE:" followed by "VINTAGE: 2017" read as a note made of the label itself — the
     * same shape 1.2.72 saved as a bottle's reference note.
     */
    @Test
    fun anEmptyNoteDoesNotEatTheVintageLine() {
        val raw = """
            MATCH: yes
            NOTE:
            VINTAGE: 2017
            ABV: 14.5
            DRINK:
            COUNTRY: USA
            REGION: Napa Valley
            APPELLATION: Carneros
            GRAPES: Tempranillo
            TAGS:
            SOURCES: https://www.artesawinery.com/tech-sheet-2017
            CAVEAT: The technical sheet is the 2017 vintage, not this bottle's.
        """.trimIndent()
        assertEquals("", ExtractionAnswer.note(raw))
    }

    /** VINTAGE is one of the block's labels, so a block of bare labels including it is no note. */
    @Test
    fun vintageIsPartOfTheFieldBlock() {
        assertTrue(ExtractionAnswer.isFieldBlock("VINTAGE:\nABV:"))
        assertFalse(ExtractionAnswer.isFieldBlock("The 2017 sheet prints 14.5%, which is close."))
    }
}
