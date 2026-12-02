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
 * left blank, and a page's number is never presented as the label's.
 */
class ScanWebTest {

    private fun label(alcohol: Double?) = Wine(
        producer = "Artesa",
        name = "Cabernet Sauvignon",
        vintage = 2021,
        alcohol = alcohol
    )

    private fun found(alcohol: Double? = null, drinkFrom: Int? = null, drinkTo: Int? = null) =
        SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            alcohol = alcohol,
            drinkFrom = drinkFrom,
            drinkTo = drinkTo
        )

    @Test
    fun theLabelsOwnAbvIsNeverReplaced() {
        assertEquals(13.5, ScanWeb.withPublished(label(13.5), found(alcohol = 14.1)).alcohol)
    }

    @Test
    fun aBlankAbvTakesThePublishedOne() {
        assertEquals(14.1, ScanWeb.withPublished(label(null), found(alcohol = 14.1)).alcohol)
    }

    @Test
    fun nothingIsInventedWhenNoPageStatedOne() {
        assertNull(ScanWeb.withPublished(label(null), found()).alcohol)
        assertNull(ScanWeb.withPublished(label(null), null).alcohol)
    }

    @Test
    fun aFigureOutsideTheRangeOfWineIsNotAnAbv() {
        // A model that returns "18" for a volume or a misread lot code must not arm the gate.
        assertNull(ScanWeb.withPublished(label(null), found(alcohol = 2.5)).alcohol)
        assertNull(ScanWeb.withPublished(label(null), found(alcohol = 88.0)).alcohol)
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
