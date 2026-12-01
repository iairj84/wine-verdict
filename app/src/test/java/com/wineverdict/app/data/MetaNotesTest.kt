package com.wineverdict.app.data

import com.wineverdict.app.model.CellarData
import com.wineverdict.app.model.Wine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The repair for notes saved before the guard knew what a non-note looked like.
 *
 * The 2023 Viognier in the cellar carried the lookup's own sentence as its reference note, its tags
 * and its two pages, and the bottle page showed all of it as a published note.
 */
class MetaNotesTest {

    private val meta = "The provided text confirms the existence of this wine but does not contain " +
        "specific tasting notes describing its flavor or aroma profile."

    private val notANote = Wine(
        name = "Viognier Gamache Vineyard",
        producer = "Prospice",
        vintage = 2023,
        alcohol = 12.9,
        expertNotes = meta,
        flavorTags = listOf("peach", "minerality"),
        notesSource = "https://www.decanter.com/a https://www.vivino.com/b",
        notesCheckedAt = 1_764_000_000_000L,
        myNotes = "Opened with the stir fry."
    )

    private val realNote = Wine(
        name = "Viognier Gamache Vineyard",
        producer = "Prospice",
        vintage = 2021,
        alcohol = 12.9,
        expertNotes = "Aromatic intensity with inviting scents of peach and honeycomb; the palate " +
            "is medium-bodied and mouth-watering.",
        flavorTags = listOf("peach", "honeycomb"),
        notesSource = "https://www.decanter.com/c",
        notesCheckedAt = 1_764_000_000_000L
    )

    @Test
    fun theSentenceGoesAndTheBottleIsOfferedAgain() {
        val cleaned = notANote.cleanMetaNote()

        assertEquals("", cleaned.expertNotes)
        assertEquals(emptyList<String>(), cleaned.flavorTags)
        assertEquals("", cleaned.notesSource)
        assertEquals("never asked, so the details pass offers it again", 0L, cleaned.notesCheckedAt)
        assertEquals("the ABV it did learn stays", 12.9, cleaned.alcohol ?: 0.0, 0.0)
        assertEquals("the user's own note is not the app's to touch", "Opened with the stir fry.", cleaned.myNotes)
    }

    @Test
    fun aBlockOfFieldLabelsGoesToo() {
        val labelled = notANote.copy(
            expertNotes = "ABV:\nDRINK:\nCOUNTRY:\nREGION:\nAPPELLATION:\nGRAPES:",
            notesSource = "https://static1.squarespace.com/a https://www.cellartracker.com/b",
            flavorTags = emptyList()
        )

        val cleaned = labelled.cleanMetaNote()

        assertEquals("", cleaned.expertNotes)
        assertEquals("", cleaned.notesSource)
        assertEquals(0L, cleaned.notesCheckedAt)
        assertEquals(12.9, cleaned.alcohol ?: 0.0, 0.0)
    }

    @Test
    fun aRealNoteIsLeftExactlyAsItStands() {
        assertSame(realNote, realNote.cleanMetaNote())
    }

    @Test
    fun aCellarWithNothingToRepairIsTheSameObject() {
        val cellar = CellarData(wines = listOf(realNote))
        assertSame(cellar, cellar.withMetaNotesCleared())
    }

    @Test
    fun theCellarKeepsEverythingElse() {
        val cellar = CellarData(wines = listOf(notANote, realNote))
        val after = cellar.withMetaNotesCleared()

        assertEquals(2, after.wines.size)
        assertTrue(after.wines.first().expertNotes.isBlank())
        assertEquals(realNote.expertNotes, after.wines.last().expertNotes)
    }
}
