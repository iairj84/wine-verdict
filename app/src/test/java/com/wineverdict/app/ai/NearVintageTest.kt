package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second pass on a wine whose own year has no pages.
 *
 * A tech sheet is published per vintage, and the newest is often the one nobody has published yet:
 * the 2020 Artesa Tempranillo had none, while its 2016 and 2017 sheets printed the ABV, the place
 * and the grapes. The lookup asks again without the year, and the answer has to say which year it
 * read so neither the card nor the record passes a 2017 sheet off as this bottle's.
 *
 * 1.2.80 shipped the pass but never reached it: the producer query answered "only technical sheets
 * for the 2016 and 2017 vintages", and a clear no settled the lookup before the year-less query
 * ran. 1.2.81 reads the figure out of the result line itself, so the number does not depend on the
 * model agreeing to look at another year. 1.2.82 reads the sheet body too, because the figure
 * sits in the PDF while the snippet is the vineyard paragraph.
 */
class NearVintageTest {

    private val artesa = Wine(producer = "Artesa", name = "Tempranillo", vintage = 2020)

    private fun hit(title: String, snippet: String, url: String = "https://www.artesawinery.com/wines") =
        WebLookup.Hit(title = title, url = url, snippet = snippet)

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

    /** The result line the refusal was written about already prints the answer. */
    @Test
    fun aSnippetWithAnotherVintagesFigureIsTheAnswer() {
        val found = NearVintage.printed(
            artesa,
            listOf(
                hit(
                    "2017 Tempranillo Technical Sheet | Artesa",
                    "Artesa Tempranillo 2017 technical sheet: Alc. 14.5% vol, Carneros, Napa Valley."
                )
            )
        )
        assertNotNull(found)
        assertEquals(2017, found?.fromVintage)
        assertEquals(14.5, found!!.alcohol!!, 0.001)
        assertEquals("The technical sheet is the 2017 vintage, not this bottle's.", found.caveat)
        assertEquals("", found.notes)
    }

    /**
     * A result for the bottle's own year is this bottle's figure, with no caveat. 1.2.82 refused
     * it here, which left a page that printed the bottle's own ABV with nothing to contribute.
     */
    @Test
    fun theBottlesOwnYearIsItsOwnFigure() {
        val found = NearVintage.printed(
            artesa,
            listOf(hit("2020 Tempranillo | Artesa", "Artesa Tempranillo 2020, 14.2% vol."))
        )
        assertNotNull(found)
        assertEquals(14.2, found!!.alcohol!!, 0.001)
        assertNull(found.fromVintage)
        assertEquals("", found.caveat)
    }

    /** A shelf of other producers' tech sheets is not evidence about this bottle. */
    @Test
    fun aSnippetNamingAnotherProducerIsNotEvidence() {
        assertNull(
            NearVintage.printed(
                artesa,
                listOf(
                    hit(
                        "2017 Tempranillo Tech Sheet",
                        "Bodegas Muga Tempranillo 2017, 13.5% vol.",
                        url = "https://www.muga.es/tech-sheet-2017"
                    )
                )
            )
        )
    }

    /** A percentage needs its unit: "100% Tempranillo" and "5% new oak" are about something else. */
    @Test
    fun aNumberWithoutItsUnitIsNotAnAbv() {
        assertNull(NearVintage.printedIn("2017 Artesa Tempranillo: 100% Tempranillo, 5% new oak.", 2020))
    }

    /** Without a year beside it the figure belongs to no sheet, so it is not printed. */
    @Test
    fun aFigureWithNoYearBesideItIsNotUsed() {
        assertNull(NearVintage.printedIn("Artesa Tempranillo: 14.5% vol.", 2020))
        val far = "Artesa Tempranillo 2017." + " x".repeat(80) + " Alc. 14.5% vol."
        assertNull(NearVintage.printedIn(far, 2020))
    }

    /** Every shape a sheet uses: decimal comma, "alc.", "by vol.". */
    @Test
    fun theCommaAndTheAlcByVolFormsAreRead() {
        assertEquals(13.5, NearVintage.printedIn("Riesling 2016 — 13,5 % vol", 2019)?.alcohol)
        assertEquals(14.1, NearVintage.printedIn("2015 Tempranillo. ALC 14.1% BY VOL", 2018)?.alcohol)
    }

    /** A line naming two years lends its figure to the nearer one, and never to the bottle's own. */
    @Test
    fun theClosestYearOwnsTheFigure() {
        val printed = NearVintage.printedIn("2016 tech sheet 14.5% vol, older than the 2017 one", 2014)
        assertEquals(2016, printed?.vintage)
    }

    /** The model's "no" is replaced by the figure the results printed. */
    @Test
    fun aRefusalIsReplacedByTheFigureBehindIt() {
        val refused = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            caveat = "The search results only contain technical sheets for the 2016 and 2017 vintages.",
            refused = true
        )
        val printed = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            caveat = "The technical sheet is the 2017 vintage, not this bottle's.",
            alcohol = 14.5,
            fromVintage = 2017
        )
        assertEquals(printed, NearVintage.settled(artesa, refused, printed))
    }

    /** The model's place and grapes are kept, and the same year's figure is joined to them. */
    @Test
    fun aModelsFactsKeepTheirPlaceAndBorrowTheSameYearsFigure() {
        val answer = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            appellation = "Carneros",
            grapes = listOf("Tempranillo"),
            fromVintage = 2017
        )
        val printed = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            alcohol = 14.5,
            fromVintage = 2017
        )
        val settled = NearVintage.settled(artesa, answer, printed)
        assertEquals("Carneros", settled?.appellation)
        assertEquals(14.5, settled!!.alcohol!!, 0.001)
    }

    /** Another year's figure is never attached to an answer about a different year. */
    @Test
    fun anotherYearsFigureIsNotAttachedToThisAnswer() {
        val answer = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            appellation = "Carneros",
            fromVintage = 2017
        )
        val printed = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            alcohol = 14.5,
            fromVintage = 2016
        )
        assertNull(NearVintage.settled(artesa, answer, printed)?.alcohol)
    }

    /** The figure sits in the sheet, not the snippet: the snippet is the vineyard paragraph. */
    @Test
    fun aFigureInTheSheetBodyIsTheAnswerWhenTheSnippetHasNone() {
        val url = "https://www.artesawinery.com/17TempTechSheet.pdf"
        val sheet = "2017 Tempranillo Technical Data ALC: 14.1% by vol. TA: 6.3 g/L pH: 3.70"
        val found = NearVintage.printed(
            artesa,
            listOf(hit("Tempranillo - Artesa Estate", "About the vineyard, five distinct vineyards.", url)),
            pages = mapOf(url to sheet)
        )
        assertNotNull(found)
        assertEquals(2017, found!!.fromVintage)
        assertEquals(14.1, found.alcohol!!, 0.001)
    }

    /** A sheet that prints no year lends no figure: an unattributable number is no fact. */
    @Test
    fun aFigureWithNoYearBesideItIsNoAnswer() {
        val url = "https://www.artesawinery.com/TempTechSheet.pdf"
        val sheet = "Tempranillo Technical Data ALC: 14.1% by vol."
        assertNull(
            NearVintage.printed(
                artesa,
                listOf(hit("Tempranillo - Artesa Estate", "About the vineyard.", url)),
                pages = mapOf(url to sheet)
            )
        )
    }

    /** The bottle's own year is its own figure, and the card adds no caveat for it. */
    @Test
    fun theBottlesOwnYearInTheSheetBodyIsItsOwnFigure() {
        val url = "https://www.artesawinery.com/20TempTechSheet.pdf"
        val sheet = "2020 Tempranillo Technical Data ALC: 14.1% by vol."
        val found = NearVintage.printed(
            artesa,
            listOf(hit("Tempranillo - Artesa Estate", "About the vineyard.", url)),
            pages = mapOf(url to sheet)
        )
        assertNotNull(found)
        assertEquals(14.1, found!!.alcohol!!, 0.001)
        assertNull(found.fromVintage)
        assertEquals("", found.caveat)
    }

    /** A page printing both years gives the bottle's own one, not the neighbour it mentions. */
    @Test
    fun aPagePrintingBothYearsGivesTheBottlesOwn() {
        val url = "https://shop.example.com/artesa-tempranillo"
        val page = "Artesa Tempranillo 2017 was 13.5% vol. The 2020 is 14.1% by vol. and drinks now."
        val found = NearVintage.printed(
            artesa,
            listOf(hit("Artesa Tempranillo 2020", "A Napa red.", url)),
            pages = mapOf(url to page)
        )
        assertNotNull(found)
        assertEquals(14.1, found!!.alcohol!!, 0.001)
        assertNull(found.fromVintage)
    }
}
