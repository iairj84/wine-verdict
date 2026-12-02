package com.wineverdict.app.data

import com.wineverdict.app.ai.SourcedNotes
import com.wineverdict.app.model.Wine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bottle photographed in a shop gets a web lookup, and these are the rules for what it may change.
 *
 * The label is the authority on the bottle in the hand; a published page fills only what the label
 * left blank, and a page's number is never presented as the label's. The whole answer travels —
 * note, pages, flavour words, ABV, window, place, grapes — because the bottle's own page must not
 * pay for the same lookup twice.
 */
class ScanWebTest {

    private val NOW = 1_700_000_000_000L

    private fun label(alcohol: Double? = null) = Wine(
        producer = "Artesa",
        name = "Cabernet Sauvignon",
        vintage = 2021,
        alcohol = alcohol
    )

    private fun found(
        alcohol: Double? = null,
        drinkFrom: Int? = null,
        drinkTo: Int? = null
    ) = SourcedNotes(
        notes = "",
        tags = emptyList(),
        sources = emptyList(),
        alcohol = alcohol,
        drinkFrom = drinkFrom,
        drinkTo = drinkTo
    )

    private fun rich() = SourcedNotes(
        notes = "Blackcurrant and cedar, long through the finish.",
        tags = listOf("blackcurrant", "cedar"),
        sources = listOf("https://www.cellartracker.com/wine.asp?iWine=1"),
        alcohol = 14.14,
        drinkFrom = 2026,
        drinkTo = 2036,
        country = "USA",
        region = "Napa Valley",
        appellation = "Los Carneros",
        grapes = listOf("Cabernet Sauvignon")
    )

    @Test
    fun theLabelsOwnAbvIsNeverReplaced() {
        assertEquals(13.5, ScanWeb.withFound(label(13.5), found(alcohol = 14.1), NOW).alcohol)
    }

    @Test
    fun aBlankAbvTakesThePublishedOne() {
        // One decimal, like every other save: the pages print 14.14, the record keeps 14.1.
        assertEquals(14.1, ScanWeb.withFound(label(), found(alcohol = 14.14), NOW).alcohol)
    }

    @Test
    fun nothingIsInventedWhenNoPageStatedOne() {
        assertNull(ScanWeb.withFound(label(), found(), NOW).alcohol)
        // No answer at all is not a stamped miss: nothing was asked, so nothing is claimed.
        val untouched = ScanWeb.withFound(label(), null, NOW)
        assertEquals(0L, untouched.notesCheckedAt)
        assertNull(untouched.alcohol)
    }

    @Test
    fun aFigureOutsideTheRangeOfWineIsNotAnAbv() {
        // A model that returns "18" for a volume or a misread lot code must not arm the gate.
        assertNull(ScanWeb.withFound(label(), found(alcohol = 2.5), NOW).alcohol)
        assertNull(ScanWeb.withFound(label(), found(alcohol = 88.0), NOW).alcohol)
    }

    @Test
    fun theWholeAnswerTravelsOntoTheDraft() {
        val after = ScanWeb.withFound(label(), rich(), NOW)
        assertEquals("Blackcurrant and cedar, long through the finish.", after.expertNotes)
        assertEquals(listOf("blackcurrant", "cedar"), after.flavorTags)
        assertEquals("https://www.cellartracker.com/wine.asp?iWine=1", after.notesSource)
        assertEquals(14.1, after.alcohol)
        assertEquals(2026, after.drinkFrom)
        assertEquals(2036, after.drinkTo)
        assertTrue(after.hasSourcedWindow)
        assertEquals("USA", after.country)
        assertEquals("Napa Valley", after.region)
        assertEquals("Los Carneros", after.appellation)
        assertEquals(listOf("Cabernet Sauvignon"), after.grapes)
        assertEquals(NOW, after.notesCheckedAt)
        assertEquals(NOW, after.alcoholCheckedAt)
        assertEquals(NOW, after.windowCheckedAt)
        assertEquals(NOW, after.placeCheckedAt)
        assertEquals(NOW, after.grapesCheckedAt)
    }

    @Test
    fun factsTheLabelPrintedAreNeverReplaced() {
        val printed = label(alcohol = 13.5).copy(
            country = "USA",
            region = "Napa Valley",
            grapes = listOf("Merlot"),
            drinkFrom = 2024,
            drinkTo = 2030,
            drinkSource = "the back label",
            expertNotes = "The scan's own reading."
        )
        val after = ScanWeb.withFound(printed, rich(), NOW)
        assertEquals(13.5, after.alcohol)
        assertEquals("USA", after.country)
        assertEquals("Napa Valley", after.region)
        assertEquals(listOf("Merlot"), after.grapes)
        assertEquals(2024, after.drinkFrom)
        assertEquals(2030, after.drinkTo)
        assertEquals("the back label", after.drinkSource)
        // The published note still lands: the scan's prose is general knowledge, not a fact.
        assertEquals("Blackcurrant and cedar, long through the finish.", after.expertNotes)
    }

    @Test
    fun aMissStampsTheCheckAndKeepsTheScansOwnProse() {
        val prose = label().copy(expertNotes = "The scan's own reading.")
        val after = ScanWeb.withFound(prose, found(), NOW)
        assertEquals("The scan's own reading.", after.expertNotes)
        assertEquals("", after.notesSource)
        assertEquals(NOW, after.notesCheckedAt)
    }

    @Test
    fun aNeighbouringVintagesSheetFillsOnlyTheStableFacts() {
        // 2020 Artesa Tempranillo: no page of its own, 2016 and 2017 tech sheets that print the
        // ABV, the place and the grapes. Those land; the note does not, because it is not this
        // year's wine, and the scan's own prose stays where it is.
        val near = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            alcohol = 14.5,
            fromVintage = 2017,
            country = "USA",
            region = "Napa Valley",
            appellation = "Carneros",
            grapes = listOf("Tempranillo"),
            caveat = "The technical sheet is the 2017 vintage, not this bottle's."
        )
        val scan = label().copy(expertNotes = "The scan's own reading.")
        val after = ScanWeb.withFound(scan, near, NOW)
        assertEquals(14.5, after.alcohol)
        assertEquals("Carneros", after.appellation)
        assertEquals(listOf("Tempranillo"), after.grapes)
        assertEquals("The scan's own reading.", after.expertNotes)
        assertEquals("", after.notesSource)
        assertEquals(NOW, after.alcoholCheckedAt)
    }

    @Test
    fun theAbvLineNamesTheYearTheSheetDescribed() {
        assertEquals(
            "ABV 14.5% — the 2017 tech sheet, not this label.",
            ScanWeb.abvLine(found(alcohol = 14.5).copy(fromVintage = 2017))
        )
        assertEquals(
            "ABV 14.1% — read from a published page, not the label.",
            ScanWeb.abvLine(found(alcohol = 14.1))
        )
        assertNull(ScanWeb.abvLine(found()))
        assertNull(ScanWeb.abvLine(null))
    }

    @Test
    fun theSourceLineNamesThePagesAndSaysNothingWhenThereAreNone() {
        val cited = found().copy(sources = listOf("https://www.cellartracker.com/wine.asp?iWine=1"))
        assertTrue(ScanWeb.sourceLine(cited).startsWith("From the web"))
        assertTrue(ScanWeb.sourceLine(cited).contains("cellartracker.com"))
        assertEquals("", ScanWeb.sourceLine(found()))
        assertEquals("", ScanWeb.sourceLine(null))
    }

    @Test
    fun aWindowIsShownOnlyWhenItMakesSense() {
        assertEquals("Drink 2026\u20132030, per the pages.", ScanWeb.windowLine(found(drinkFrom = 2026, drinkTo = 2030)))
        assertEquals("Ready from 2026, per the pages.", ScanWeb.windowLine(found(drinkFrom = 2026)))
        assertEquals("Best by 2030, per the pages.", ScanWeb.windowLine(found(drinkTo = 2030)))
        // A window that ends before it starts is two numbers, not a window.
        assertNull(ScanWeb.windowLine(found(drinkFrom = 2030, drinkTo = 2026)))
        assertNull(ScanWeb.windowLine(found()))
        assertNull(ScanWeb.windowLine(null))
    }
}
