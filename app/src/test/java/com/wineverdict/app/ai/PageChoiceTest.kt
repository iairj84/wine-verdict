package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which pages the lookup reads the body of.
 *
 * Taken from the real results for the 2023 Prospice Viognier: the pages that name that bottle sat
 * under a run of other producers' Viogniers, so the two bodies the lookup read described a
 * different wine and the bottle read as undocumented.
 */
class PageChoiceTest {

    private val wine = Wine(
        producer = "Prospice",
        name = "Viognier Gamache Vineyard",
        vintage = 2023
    )

    private fun hit(title: String, url: String, snippet: String = "") =
        WebLookup.Hit(title = title, url = url, snippet = snippet)

    private val thisWine = hit(
        "2023 Prospice Viognier Gamache Vineyard - CellarTracker",
        "https://www.cellartracker.com/wine.asp?iWine=4962708",
        "Average of 89 points in 2 community wine reviews"
    )
    private val vivino = hit(
        "Prospice Gamache Vineyard Viognier | Vivino",
        "https://www.vivino.com/en/prospice-gamache-vineyard-viognier/w/8445499"
    )
    private val decanter = hit(
        "Prospice, Gamache Vineyard Viognier, Columbia Valley",
        "https://www.decanter.com/wine-reviews/usa/prospice-gamache-vineyard-viognier"
    )
    private val otherViognier = hit(
        "2023 Viognier - JUSTIN Winery",
        "https://www.justinwine.com/product/2023-viognier-750"
    )
    private val otherTechSheet = hit(
        "PDF 2023 Viognier GR - gramercycellars.com",
        "https://gramercycellars.com/wp-content/uploads/2025/05/2023-Viognier-Tech-Sheet.pdf"
    )

    @Test
    fun theTermsAreTheBottlesOwnWords() {
        assertEquals(listOf("prospice", "viognier", "gamache"), PageChoice.terms(wine))
    }

    @Test
    fun wordsThatNameNoWineAreNotTerms() {
        // "Vineyard", "wines" and "reserve" describe a shelf, not a bottle.
        val vague = Wine(producer = "Wines", name = "Vineyard Reserve")
        assertTrue(PageChoice.terms(vague).isEmpty())
    }

    @Test
    fun thePagesThatNameTheWineAreReadFirst() {
        val ordered = PageChoice.ordered(
            listOf(otherTechSheet, otherViognier, thisWine, decanter, vivino),
            wine
        )
        // All three name the bottle; the engine's order is kept between them.
        assertEquals(listOf(thisWine, decanter, vivino), ordered.take(3))
        assertEquals(listOf(otherTechSheet, otherViognier), ordered.drop(3))
    }

    @Test
    fun theSnippetCountsAsNamingTheWine() {
        // CellarTracker's body is unreadable; its title and snippet are what prove it is this bottle.
        assertTrue(PageChoice.names(thisWine, wine) >= 3)
        assertTrue(PageChoice.names(otherTechSheet, wine) < PageChoice.names(thisWine, wine))
    }

    @Test
    fun aSearchThatNeverFoundTheBottleNamesNothing() {
        // One word — the grape — is a shelf of other producers' Viogniers, not this bottle.
        assertFalse(PageChoice.namesAny(listOf(otherViognier, otherTechSheet), wine))
        assertFalse(PageChoice.namesAny(emptyList(), wine))
        assertTrue(PageChoice.namesAny(listOf(otherViognier, thisWine), wine))
    }
}
