package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The producer's own page, found before the general web is asked.
 *
 * A wrong answer here sends the lookup to shops first and the tech sheet never gets read, so the
 * shapes real producer hosts take are covered: the name glued together, hyphens, a www prefix,
 * accents on the record, and the short words that must never count as a match.
 */
class ProducerLookupTest {

    @Test
    fun queryNamesTheBottlingAndAsksForTheTechSheet() {
        val wine = Wine(producer = "Domaine Serene", name = "Pinot Noir", vintage = 2021)
        assertEquals("Domaine Serene Pinot Noir 2021 tech sheet", ProducerLookup.query(wine))
    }

    @Test
    fun querySkipsWhatTheRecordDoesNotHave() {
        assertEquals("Domaine Serene tech sheet", ProducerLookup.query(Wine(producer = "Domaine Serene")))
    }

    @Test
    fun producerDomainOutranksShops() {
        val producer = "Domaine Serene"
        val own = ProducerLookup.hostScore("https://www.domaineserene.com/wines/pinot-noir", producer)
        val shop = ProducerLookup.hostScore("https://www.wine.com/product/domaine-serene-pinot", producer)
        assertTrue(own > shop)
        assertEquals(0, shop)
    }

    @Test
    fun hyphensAndAccentsDoNotHideTheProducer() {
        assertEquals(
            2,
            ProducerLookup.hostScore("https://www.chateau-margaux.com/en", "Château Margaux")
        )
    }

    @Test
    fun shortWordsProveNothing() {
        // "du" sits in countless hosts; only the long words may score.
        assertEquals(2, ProducerLookup.hostScore("https://chateauducedre.com", "Château du Cèdre"))
        assertEquals(0, ProducerLookup.hostScore("https://duvin.example.com", "Château du Cèdre"))
    }

    @Test
    fun unusableUrlsScoreNothing() {
        assertEquals(0, ProducerLookup.hostScore("not a url", "Domaine Serene"))
        assertEquals(0, ProducerLookup.hostScore("", "Domaine Serene"))
        assertEquals(0, ProducerLookup.hostScore("https://www.wine.com", ""))
    }

    @Test
    fun orderingKeepsTheEngineRankOnTies() {
        val urls = listOf(
            "https://www.wine.com/a",
            "https://www.domaineserene.com/wines",
            "https://shop.example.com/b"
        )
        val ordered = urls.sortedByDescending { ProducerLookup.hostScore(it, "Domaine Serene") }
        assertEquals(
            listOf(
                "https://www.domaineserene.com/wines",
                "https://www.wine.com/a",
                "https://shop.example.com/b"
            ),
            ordered
        )
    }

    @Test
    fun aMisspelledProducerStillFindsItsOwnSite() {
        // The label read as "Propisce"; the winery spells it "Prospice".
        assertTrue(ProducerLookup.resembles("https://www.prospice.wine/todays-tasting/", "Propisce"))
        assertTrue(ProducerLookup.resembles("https://www.prospice.wine/", "Prospice"))
        assertTrue(ProducerLookup.resembles("https://domaineserenewines.com/", "Domaine Serene"))
    }

    @Test
    fun aStrangersHostIsNotTheProducers() {
        assertFalse(ProducerLookup.resembles("https://www.vivino.com/en/x/w/8445499", "Propisce"))
        assertFalse(ProducerLookup.resembles("https://www.cellartracker.com/wine.asp?iWine=1", "Propisce"))
        assertFalse(ProducerLookup.resembles("https://gramercycellars.com/pdf", "Prospice"))
        assertFalse(ProducerLookup.resembles("not a url", "Prospice"))
    }

    @Test
    fun theSiteQueryAsksThatSiteForTheCuvee() {
        val wine = Wine(producer = "Propisce", name = "Viognier Gamache Vineyard", vintage = 2023)
        assertEquals(
            "site:prospice.wine Viognier Gamache Vineyard",
            ProducerLookup.siteQuery(wine, "prospice.wine")
        )
    }

    @Test
    fun theHostIsWhatTheUrlNames() {
        assertEquals("prospice.wine", ProducerLookup.hostOf("https://www.Prospice.wine/todays-tasting/"))
        assertEquals(null, ProducerLookup.hostOf("not a url"))
        assertEquals(null, ProducerLookup.hostOf(""))
    }
}
