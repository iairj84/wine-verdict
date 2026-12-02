package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The card's sentence on a miss is the app's, and one bottle is looked up once.
 *
 * Scanning the 2020 Artesa twice gave two different answers back to back — "only technical
 * sheets for 2016 and 2017", then "the results do not confirm a Napa Valley 2020" — because the
 * sentence shown was the extraction model's caveat, regenerated from a fresh result set on every
 * scan. The miss sentence is now built from what the searches named, so the same bottle shows the
 * same card, and the lookup itself is kept under the bottle's identity until "Look up again".
 */
class LookupAnswerTest {

    private val artesa = Wine(producer = "Artesa", name = "Tempranillo", vintage = 2020)

    private fun hit(title: String, snippet: String, url: String = "https://example.com/sheet") =
        WebLookup.Hit(title = title, url = url, snippet = snippet)

    private fun miss(
        caveat: String = "The search results do not confirm an Artesa Tempranillo.",
        alcohol: Double? = null,
        fromVintage: Int? = null,
        appellation: String = ""
    ) = SourcedNotes(
        notes = "",
        tags = emptyList(),
        sources = emptyList(),
        caveat = caveat,
        alcohol = alcohol,
        fromVintage = fromVintage,
        appellation = appellation,
        refused = true
    )

    /** The other vintages the searches named this cuvée for are the explanation. */
    @Test
    fun aMissNamesTheYearsTheSearchNamed() {
        val hits = listOf(
            hit("2017 Tempranillo - Artesa", "The technical sheet for the 2017 vintage."),
            hit("Tempranillo - Artesa", "The 2016 sheet prints the blend."),
            hit("Artesa Rioja", "A Spanish red, 2021.")
        )
        val line = missLine(artesa, hits)
        assertTrue(line, line.contains("the 2020 bottling"))
        assertTrue(line, line.contains("2016 and 2017"))
        assertFalse(line, line.contains("2021"))
    }

    @Test
    fun aMissWithNoNamedYearsSaysSoPlainly() {
        val line = missLine(artesa, listOf(hit("Artesa Rioja", "A Spanish red.")))
        assertEquals("No published page described the 2020 bottling, so nothing was added.", line)
    }

    @Test
    fun aMissWithoutAVintageNamesNoYear() {
        val wine = Wine(producer = "Artesa", name = "Tempranillo")
        val line = missLine(wine, listOf(hit("2017 Tempranillo - Artesa", "The 2017 sheet.")))
        assertEquals("No published page described this bottling, so nothing was added.", line)
    }

    /** A page about the grape alone names nothing: one word is a shelf, not a bottling. */
    @Test
    fun aHitNamingOnlyTheGrapeNamesNoYear() {
        val line = missLine(artesa, listOf(hit("Tempranillo tech sheets", "Many 2019 sheets.")))
        assertEquals("No published page described the 2020 bottling, so nothing was added.", line)
    }

    /** The model's sentence about the search is dropped on a miss. */
    @Test
    fun modelCommentaryAboutTheSearchIsDroppedOnAMiss() {
        val line = cardAnswer(artesa, miss(), emptyList()).caveat
        assertFalse(line, line.contains("search results"))
        assertTrue(line, line.startsWith("No published page described the 2020 bottling"))
    }

    /** Facts without a note say what the pages gave: the number speaks, the prose does not. */
    @Test
    fun factsWithoutANoteSayWhatThePagesGave() {
        val answered = cardAnswer(artesa, miss(caveat = "Thin pages.", alcohol = 14.1), emptyList())
        assertEquals("The pages printed the ABV but no tasting note.", answered.caveat)
        assertEquals(14.1, answered.alcohol!!, 0.001)
    }

    @Test
    fun factsFromAnotherVintageNameThatYear() {
        val answered = cardAnswer(
            artesa,
            miss(caveat = "Not the 2020.", alcohol = 14.1, fromVintage = 2017),
            emptyList()
        )
        assertEquals("The technical sheet is the 2017 vintage, not this bottle's.", answered.caveat)
    }

    /** A note is the answer: the sentence rule only governs the blank-note card. */
    @Test
    fun aNoteIsNeverRewritten() {
        val noted = SourcedNotes(
            notes = "Dark cherry and cedar.",
            tags = listOf("cherry"),
            sources = listOf("https://example.com")
        )
        assertEquals(noted, cardAnswer(artesa, noted, emptyList()))
    }

    /** The second scan reuses the first answer instead of paying for a second search. */
    @Test
    fun aSecondScanReusesTheFirstAnswer() = runBlocking {
        val cache = PlaceScout.Cache<SourcedNotes>(3_600_000L)
        var calls = 0
        val answer = miss(caveat = "First answer.")
        val first = memoNotes(cache, artesa, refresh = false) { calls++; answer }
        val second = memoNotes(cache, artesa, refresh = false) { calls++; answer }
        assertEquals(1, calls)
        assertEquals(first, second)
    }

    /** "Look up again" is the only thing that pays for a second search. */
    @Test
    fun lookUpAgainPaysForASecondSearch() = runBlocking {
        val cache = PlaceScout.Cache<SourcedNotes>(3_600_000L)
        var calls = 0
        val answer = miss(caveat = "An answer.")
        memoNotes(cache, artesa, refresh = false) { calls++; answer }
        val refreshed = memoNotes(cache, artesa, refresh = true) { calls++; answer }
        assertEquals(2, calls)
        assertEquals(answer, refreshed)
    }

    /** The page's own-year figure fills an answer the model left without one. */
    @Test
    fun aPagesOwnYearFigureFillsTheModelsBlank() {
        val figure = SourcedNotes(notes = "", tags = emptyList(), sources = emptyList(), alcohol = 14.1)
        assertEquals(14.1, withFigure(miss(), figure).alcohol!!, 0.001)
    }

    /** A figure the model already gave is never overwritten by a second read. */
    @Test
    fun anAnswerThatAlreadyHasAFigureKeepsIt() {
        val figure = SourcedNotes(notes = "", tags = emptyList(), sources = emptyList(), alcohol = 14.1)
        assertEquals(13.5, withFigure(miss(alcohol = 13.5), figure).alcohol!!, 0.001)
    }

    /** Another year's figure is the near-vintage pass's answer, not a silent join. */
    @Test
    fun anotherYearsFigureDoesNotJoinSilently() {
        val figure = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = emptyList(),
            alcohol = 14.1,
            fromVintage = 2017
        )
        assertEquals(null, withFigure(miss(), figure).alcohol)
    }

    /** The winery's paragraph and the sheet's figure are two pages, and the card wants both. */
    @Test
    fun aNoteWithoutAFigureTakesTheSheetsFigure() {
        val note = SourcedNotes(
            notes = "Intense varietal character, boysenberry and plum.",
            tags = listOf("plum"),
            sources = listOf("https://www.artesawinery.com/tempranillo")
        )
        val figure = SourcedNotes(
            notes = "",
            tags = emptyList(),
            sources = listOf("https://www.artesawinery.com/17TempTechSheet.pdf"),
            caveat = "The technical sheet is the 2017 vintage, not this bottle's.",
            alcohol = 14.1,
            fromVintage = 2017
        )
        val joined = withNearFigure(note, figure)
        assertEquals(note.notes, joined.notes)
        assertEquals(14.1, joined.alcohol!!, 0.001)
        assertEquals(2017, joined.fromVintage)
        assertEquals(figure.caveat, joined.caveat)
    }

    /** This bottle's own figure joins quietly and leaves the note's own sentence alone. */
    @Test
    fun anOwnYearFigureKeepsTheNotesCaveat() {
        val note = SourcedNotes(
            notes = "Plum and leather.",
            tags = emptyList(),
            sources = emptyList(),
            caveat = "A thin source."
        )
        val figure = SourcedNotes(notes = "", tags = emptyList(), sources = emptyList(), alcohol = 13.9)
        val joined = withNearFigure(note, figure)
        assertEquals(13.9, joined.alcohol!!, 0.001)
        assertEquals(null, joined.fromVintage)
        assertEquals("A thin source.", joined.caveat)
    }

    /** A note that already carries its own figure keeps it. */
    @Test
    fun aNoteWithItsOwnFigureKeepsIt() {
        val note = SourcedNotes(
            notes = "Plum.",
            tags = emptyList(),
            sources = emptyList(),
            alcohol = 13.5
        )
        val figure = SourcedNotes(notes = "", tags = emptyList(), sources = emptyList(), alcohol = 14.1, fromVintage = 2017)
        assertEquals(13.5, withNearFigure(note, figure).alcohol!!, 0.001)
    }

    /** No figure anywhere leaves the note exactly as the model wrote it. */
    @Test
    fun aNoteWithNoFigureAnywhereIsLeftAlone() {
        val note = SourcedNotes(notes = "Plum.", tags = emptyList(), sources = emptyList(), caveat = "A thin source.")
        assertEquals(note, withNearFigure(note, null))
    }

    /** A tech sheet's text is short and dense: dropping it for length loses the figure. */
    @Test
    fun aShortSheetThatPrintsAFigureIsKept() {
        val sheet = "2017 Tempranillo Technical Data ALC: 14.1% by vol."
        assertTrue(sheet.length < 400)
        assertTrue(usableBody(sheet, 2020))
    }

    /** A short page with nothing in it is still not evidence. */
    @Test
    fun aShortPageWithNoFigureIsDropped() {
        assertFalse(usableBody("Home | About | Shop", 2020))
    }

    /** Prose of reading length needs no figure to be kept. */
    @Test
    fun aLongPageIsKeptWhateverItPrints() {
        assertTrue(usableBody("The wine smells of plum. ".repeat(30), 2020))
    }

    /** A failure is not an answer and is never kept. */
    @Test
    fun aFailureIsNotKept() = runBlocking {
        val cache = PlaceScout.Cache<SourcedNotes>(3_600_000L)
        var calls = 0
        val answer = miss(caveat = "An answer.")
        try {
            memoNotes(cache, artesa, refresh = false) { calls++; throw AiException("boom") }
        } catch (e: AiException) {
            // Expected: the failure passes through and nothing is stored.
        }
        memoNotes(cache, artesa, refresh = false) { calls++; answer }
        assertEquals(2, calls)
    }
}
