package com.wineverdict.app.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A lookup's answer is either about the wine or about the search, and only the first is a note.
 *
 * The sentence this was built for was saved as a bottle's reference note in 1.2.70 and printed under
 * an Ask answer, credited to two pages that had described nothing: the guards looked for "no specific
 * tasting notes" and "describe", and it said "does not contain specific tasting notes describing".
 */
class NoteGuardTest {

    private val metaFromTheRecord = "The provided text confirms the existence of this wine but does " +
        "not contain specific tasting notes describing its flavor or aroma profile."

    @Test
    fun theSentenceThatWasSavedAsANoteIsNotOne() {
        assertTrue(NoteGuard.isMetaAnswer(metaFromTheRecord))
        assertFalse(NoteGuard.usable(metaFromTheRecord))
    }

    @Test
    fun theOlderPhrasingIsStillAMiss() {
        assertTrue(NoteGuard.isMetaAnswer("Specific tasting notes for the 2018 vintage are not available."))
        assertTrue(NoteGuard.isMetaAnswer("No tasting notes were found on this page for this wine."))
        assertTrue(NoteGuard.isMetaAnswer("The pages are not described in the available text."))
    }

    @Test
    fun aModelSayingItCouldNotDoTheJobIsAMiss() {
        assertTrue(NoteGuard.isRefusal("The pages do not describe this bottling."))
        assertTrue(NoteGuard.isRefusal("I cannot find tasting information for this wine."))
        assertFalse(NoteGuard.usable("I could not identify this wine from the pages."))
    }

    @Test
    fun aRealNoteSurvives() {
        assertTrue(
            NoteGuard.usable(
                "This Syrah from the foothills of the Blue Mountains features a savory nose with " +
                    "aromas of pipe tobacco, wet stone, clay soils, and boysenberry."
            )
        )
        assertTrue(
            NoteGuard.usable(
                "This 2021 vintage offers aromatic intensity with inviting scents of peach and " +
                    "honeycomb. The palate is medium-bodied and mouth-watering, featuring a balanced " +
                    "structure and a compelling mineral finish."
            )
        )
    }

    @Test
    fun aNoteThatMentionsAbsenceStillSurvives() {
        // A tasting note may say a flavour is missing; that is the wine, not the search.
        assertTrue(NoteGuard.usable("No notes of oak here, only graphite and cassis across the palate."))
        assertTrue(
            NoteGuard.usable(
                "There are no tasting notes of vanilla in this bottle, only stone fruit and a " +
                    "long mineral finish."
            )
        )
    }

    @Test
    fun aFragmentIsNotANote() {
        assertFalse(NoteGuard.usable("Lovely."))
    }

    @Test
    fun aBlockOfFieldLabelsIsNotANote() {
        // 1.2.72 saved exactly this as the 2023 Viognier's reference note: 52 characters, so long
        // enough to pass the length rule, and nothing in it about the wine.
        val labels = "ABV:\nDRINK:\nCOUNTRY:\nREGION:\nAPPELLATION:\nGRAPES:"

        assertTrue(NoteGuard.isFieldBlock(labels))
        assertFalse(NoteGuard.usable(labels))
        assertFalse(NoteGuard.isMetaAnswer(labels))
    }

    @Test
    fun aCaveatThatSaysThePagesHoldNoDescriptionDisownsTheNote() {
        // 1.2.75 saved this blurb as the 2023 Viognier's reference note, under this caveat.
        val caveat = "The search results confirm the existence of this specific wine but do " +
            "not provide tasting notes or technical details."
        val blurb = "This wine is sourced from the Gamache Vineyard in Washington. It is " +
            "crafted to showcase the specific characteristics of this site."

        assertTrue(NoteGuard.usable(blurb))
        assertTrue(NoteGuard.caveatDisownsNotes(caveat))
        assertFalse(NoteGuard.usableAnswer(blurb, caveat))
        assertFalse(NoteGuard.usableAnswer(metaFromTheRecord, caveat))
    }

    @Test
    fun aCaveatAboutAnEmptyPageDisownsIt() {
        assertTrue(NoteGuard.caveatDisownsNotes("No tasting notes were found for this wine."))
        assertTrue(NoteGuard.caveatDisownsNotes("The pages do not contain a description of it."))
        assertTrue(NoteGuard.caveatDisownsNotes("The excerpt confirms only the existence of the wine."))
    }

    @Test
    fun aCaveatNamingANeighbouringVintageKeepsItsNote() {
        // The producer's own site is asked precisely to bring back the note beside this vintage;
        // its caveat has to be able to say so without deleting what it explains.
        val note = "Ripe pear and jasmine blossom, Meyer lemon curd and a silky lees-aged texture."
        for (caveat in listOf(
            "The note is from the 2024 bottling rather than the 2023.",
            "No tasting notes for the 2023 were found, so this note is the 2024 vintage.",
            "The page describes the 2024 Gamache Vineyard Viognier."
        )) {
            assertFalse(NoteGuard.caveatDisownsNotes(caveat))
            assertTrue(NoteGuard.usableAnswer(note, caveat))
        }
    }

    @Test
    fun aCaveatAboutSomethingElseKeepsItsNote() {
        assertFalse(NoteGuard.caveatDisownsNotes(""))
        assertFalse(NoteGuard.caveatDisownsNotes("The alcohol figure was not printed, so it is left empty."))
        assertTrue(
            NoteGuard.usableAnswer(
                "Bright and fresh, with yellow peach, pear and a lifted citrus finish.",
                "The alcohol figure was not printed, so it is left empty."
            )
        )
    }

    @Test
    fun aNoteHasToBeAboutTheWineRatherThanThePages() {
        // The qualifier alone is not enough: the tail has to point at a page or a source, which is
        // what keeps "no tasting notes of vanilla" out of the meta bucket.
        assertFalse(NoteGuard.isMetaAnswer("No tasting notes of vanilla in this bottle."))
        assertTrue(NoteGuard.isMetaAnswer("No published tasting notes on this wine's page."))
    }
}
