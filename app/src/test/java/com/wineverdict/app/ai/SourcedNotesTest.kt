package com.wineverdict.app.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a lookup's answer ends the lookup.
 *
 * The producer pass and the general query are two searches of the same web. A note ends it, and so
 * does a plain "no" with a reason — that sentence is the answer, and asking again only replaces it
 * with the second query's vaguer miss (1.2.73 showed that on the 2023 Viognier).
 */
class SourcedNotesTest {

    private val reason = "The tech sheet describes a different bottling than this one."

    @Test
    fun aNoteSettlesTheLookup() {
        assertTrue(
            SourcedNotes(
                notes = "A savory nose of pipe tobacco, wet stone and boysenberry.",
                tags = listOf("savory"),
                sources = listOf("https://www.cellartracker.com/b")
            ).settles
        )
    }

    @Test
    fun aClearNoWithAReasonSettlesItToo() {
        assertTrue(
            SourcedNotes(notes = "", tags = emptyList(), sources = emptyList(), caveat = reason, refused = true)
                .settles
        )
    }

    @Test
    fun aNoWithNothingToSayFallsThrough() {
        // Nothing to print and nothing to explain: the general query is still worth asking.
        assertFalse(
            SourcedNotes(notes = "", tags = emptyList(), sources = emptyList(), refused = true).settles
        )
    }

    @Test
    fun aThinAnswerDoesNotSettleIt() {
        assertFalse(SourcedNotes(notes = "", tags = emptyList(), sources = emptyList()).settles)
        assertFalse(
            SourcedNotes(notes = "", tags = emptyList(), sources = emptyList(), caveat = reason).settles
        )
    }
}
