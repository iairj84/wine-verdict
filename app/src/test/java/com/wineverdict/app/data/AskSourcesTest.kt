package com.wineverdict.app.data

import com.wineverdict.app.ai.Prompts
import com.wineverdict.app.model.CellarData
import com.wineverdict.app.model.Wine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What an Ask answer can be held to, and what the digest lets the model see.
 *
 * The case this exists for: an answer credited a bottle with "green pepper and smoked meats" while
 * the bottle's own reference note said pipe tobacco, wet stone and boysenberry. The note was on the
 * record and in the prompt, but only its first 140 characters were, and the tasting words the answer
 * used were nowhere in it.
 */
class AskSourcesTest {

    private val syrah = Wine(
        name = "Syrah Les Collines Vineyard",
        producer = "Propisce",
        vintage = 2022,
        region = "Walla Walla Valley",
        expertNotes = NOTE,
        notesSource = "https://www.wine-searcher.com/wine/1 https://owenbargreen.com/2023/11/02/"
    )

    private val cabernetFranc = Wine(
        name = "Cabernet Franc Phinny Hill",
        producer = "Propisce",
        vintage = 2022,
        expertNotes = "Black raspberry and bay leaf, with a firm, dusty finish.",
        notesSource = "https://www.wine-searcher.com/wine/2"
    )

    @Test
    fun theBottleTheAnswerNamesCarriesTheRecordsLine() {
        // The answer reorders the title — producer before the cuvée — which is what the model does,
        // and a name has to still match or the line would be missing exactly when it is needed.
        val answer = "2022 Propisce Syrah Les Collines Vineyard\n\n" +
            "This wine is a perfect match because its savory notes of green pepper and smoked meats " +
            "mirror the soy and ginger in your stir fry."

        val cited = AskSources.cited(answer, listOf(syrah))

        assertEquals(1, cited.size)
        assertEquals("2022 Syrah Les Collines Vineyard \u00b7 Propisce", cited[0].title)
        assertEquals(NOTE, cited[0].note)
        assertEquals(
            "From the web \u00b7 www.wine-searcher.com \u00b7 owenbargreen.com",
            cited[0].from
        )
        assertTrue(
            "the record's words are the ones that print, not the answer's",
            answer.contains("smoked meats") && !cited[0].note.contains("smoked")
        )
    }

    @Test
    fun aBottleTheAnswerDoesNotNameIsNotCited() {
        val answer = "2022 Propisce Syrah Les Collines Vineyard is the one to open."
        assertEquals(emptyList<AskSources.Cited>(), AskSources.cited(answer, listOf(cabernetFranc)))
    }

    @Test
    fun aGrapeOnItsOwnIsNotABottle() {
        // "2022 Syrah" is one long word once the vintage is set aside, so it matches every answer
        // that says "Syrah" and would credit the wrong bottle's note to a sentence about the grape.
        val bare = Wine(name = "Syrah", vintage = 2022, expertNotes = NOTE, notesSource = "https://a.example/1")
        val answer = "A 2022 Syrah from Walla Walla would work; its pepper suits the beef."
        assertEquals(emptyList<AskSources.Cited>(), AskSources.cited(answer, listOf(bare)))
    }

    @Test
    fun theLinesFollowTheOrderTheAnswerNamesThem() {
        val answer = "Skip the 2022 Cabernet Franc Phinny Hill at 14.4%. " +
            "Open the 2022 Propisce Syrah Les Collines Vineyard instead."
        val cited = AskSources.cited(answer, listOf(syrah, cabernetFranc))
        assertEquals(
            listOf(
                "2022 Cabernet Franc Phinny Hill \u00b7 Propisce",
                "2022 Syrah Les Collines Vineyard \u00b7 Propisce"
            ),
            cited.map { it.title }
        )
    }

    @Test
    fun twoVintagesOfOneWineAreOrderedByTheirOwnYear() {
        // The whole title is shared — Viognier, Gamache, Vineyard, Prospice — so the order has to
        // come from the year, or the 2023 (named second) printed above the 2021.
        val twentyOne = Wine(name = "Viognier Gamache Vineyard", producer = "Prospice", vintage = 2021)
        val twentyThree = Wine(name = "Viognier Gamache Vineyard", producer = "Prospice", vintage = 2023)
        val answer = "2021 Prospice Viognier Gamache Vineyard is the pick. The 2023 Prospice " +
            "Viognier Gamache Vineyard loses because it is younger."

        assertEquals(
            listOf(
                "2021 Viognier Gamache Vineyard \u00b7 Prospice",
                "2023 Viognier Gamache Vineyard \u00b7 Prospice"
            ),
            AskSources.cited(answer, listOf(twentyThree, twentyOne)).map { it.title }
        )
    }

    @Test
    fun aBottleNobodyHasLookedUpSaysSoRatherThanGoingQuiet() {
        val bare = Wine(name = "Barolo Riserva", producer = "Cascina Chicco", vintage = 2018)
        val cited = AskSources.cited("Open the 2018 Cascina Chicco Barolo Riserva.", listOf(bare))
        assertEquals(1, cited.size)
        assertEquals("", cited[0].note)
        assertEquals("", cited[0].from)
    }

    @Test
    fun anAnswerNamingMoreBottlesThanAPickKeepsFour() {
        val cellar = (1..6).map { n ->
            Wine(name = "Single Vineyard $n", producer = "Test Cellars", vintage = 2020)
        }
        val answer = cellar.joinToString(" ") { it.title }
        assertEquals(4, AskSources.cited(answer, cellar).size)
    }

    @Test
    fun aSourceListPrintsEachHostOnce() {
        assertEquals(
            "wine-searcher.com \u00b7 owenbargreen.com",
            AskSources.sourceHosts(
                "https://wine-searcher.com/a https://wine-searcher.com/b https://owenbargreen.com/c"
            )
        )
    }

    @Test
    fun theChatDigestCarriesTheWholeNoteAndNotTheFirst140Characters() {
        assertTrue("the fixture has to be longer than the old window", NOTE.length > 160)
        val system = Prompts.chat(
            tasteMd = "taste",
            cellar = CellarData(wines = listOf(syrah)),
            currency = "USD"
        )
        assertTrue(system, system.contains(NOTE))
        assertTrue(
            "the note's second sentence used to be cut off, which is the gap the answer filled",
            system.contains("offering outstanding length and minerality.")
        )
    }

    @Test
    fun thePromptForbidsRankingTwoVintagesOnQuality() {
        val system = Prompts.chat(
            tasteMd = "taste",
            cellar = CellarData(wines = listOf(syrah, cabernetFranc)),
            currency = "USD"
        )
        assertTrue(
            system,
            system.contains(
                "Two vintages of the same wine are not ranked against each other on quality."
            )
        )
    }

    private companion object {
        /**
         * The note on the bottle the question was asked about, verbatim from its page: pipe tobacco,
         * wet stone, clay soils and boysenberry. No smoked meat and no green pepper anywhere in it.
         */
        const val NOTE = "This Syrah from the foothills of the Blue Mountains features a savory " +
            "nose with aromas of pipe tobacco, wet stone, clay soils, and boysenberry. On the " +
            "palate, it is fresh and beautifully textured, offering outstanding length and " +
            "minerality."
    }
}
