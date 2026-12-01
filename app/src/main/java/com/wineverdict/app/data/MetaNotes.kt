package com.wineverdict.app.data

import com.wineverdict.app.ai.NoteGuard
import com.wineverdict.app.model.CellarData
import com.wineverdict.app.model.Wine

/**
 * The notes already in the record that were never notes.
 *
 * Before 1.2.71 a lookup could save the model's account of its own search as a bottle's reference
 * note — "The provided text confirms the existence of this wine but does not contain specific
 * tasting notes describing its flavor or aroma profile" — stamped with the pages that had failed to
 * describe the wine. The bottle page then showed it as a published note, and an Ask answer printed
 * it beside the answer as though those pages had said it. Before 1.2.73 it could save the answer's
 * field labels the same way — "ABV:" with nothing after it, then "DRINK:", and so on.
 *
 * The lookup refuses both now ([NoteGuard]); this clears the ones it let through, on the way in and
 * on a restore, the same way [withPlaceholdersCleared] clears an import filler.
 */
internal fun CellarData.withMetaNotesCleared(): CellarData {
    val cleaned = wines.map { it.cleanMetaNote() }
    return if (cleaned == wines) this else copy(wines = cleaned)
}

/**
 * A bottle without a sentence standing where its note should be — one about the search, or the
 * lookup's own labels.
 *
 * The note goes, and its flavour words and pages with it, because they were read off the same
 * non-answer. The notes stamp resets to 0 — never asked — so the details pass offers the bottle
 * again: a note that was never a note must not read as a bottle somebody has already checked.
 * Nothing else on the record is touched, and a note with even one real descriptor in it is left
 * exactly as it stands.
 */
internal fun Wine.cleanMetaNote(): Wine {
    if (expertNotes.isBlank()) return this
    if (!NoteGuard.isNotANote(expertNotes) && !NoteGuard.isFieldBlock(expertNotes)) return this
    return copy(
        expertNotes = "",
        flavorTags = emptyList(),
        notesSource = "",
        notesCheckedAt = 0
    )
}
