package com.wineverdict.app.ai

/**
 * What a lookup's answer may be saved as a tasting note, and what is only a sentence about the search.
 *
 * A model asked for a published note has two ways to answer without one: it refuses ("the pages do
 * not describe this bottling"), or it narrates its own search ("the provided text confirms the
 * existence of this wine but does not contain specific tasting notes"). The second is worse than the
 * first, because it reads like a description: 1.2.71 found one saved as a bottle's reference note
 * and printed under an Ask answer, credited to the pages that had failed to describe the wine. The
 * third way is not to write a note at all: 1.2.72 saved the answer's own field labels — "ABV:" with
 * nothing after it, then "DRINK:", and so on — because the reader ran NOTE on to the next label it
 * knew ([ExtractionAnswer]).
 *
 * The patterns here are deliberately about the *search*, not about wine words, and every one of them
 * needs a phrase a tasting note has no reason to contain — "not available" alone is not enough, and
 * "no notes of oak" must survive. One definition, because the lookup and the repair of notes saved
 * before it must agree on what counts.
 */
object NoteGuard {

    /** Below this a note is a fragment, not a description: the lookup's rule, not a record's. */
    const val MIN_NOTE = 40

    /** A model saying it could not do the job. */
    private val REFUSAL = Regex(
        "(?i)(does not|doesn't|do not|did not|cannot|can't|could not|unable to|no information|" +
            "not enough).{0,60}" +
            "(describe|describing|description|match|matching|information|say|find|identify|confirm)"
    )

    /** A model describing its search instead of the wine. */
    private val META = Regex(
        "(?i)(" +
            "no (specific |published |available |usable )?(tasting|flavour|flavor|sensory) notes" +
            ".{0,60}(text|page|pages|source|excerpt|content|search|this wine|this bottling)" +
            "|(does not|doesn't|do not|did not) (contain|include|provide|offer|give)" +
            ".{0,40}(tasting|flavour|flavor|sensory|description|detail)" +
            "|tasting notes (for|of) .{0,60}(are|is|were) (not|un)" +
            "|not (available|published|provided|found|given)" +
            "|while (specific )?tasting notes" +
            "|(confirms?|confirming) (only )?the existence" +
            "|the (provided|supplied|given|attached) (text|excerpt|content|page|pages|material)" +
            "|(text|excerpt|page|pages|content) (does not|doesn't|do not|did not)" +
            " (contain|describe|include|mention|offer)" +
            "|(no|any) (specific )?(tasting )?(note|notes) (was|were) (found|provided|published)" +
            "|(is|are|was|were) not (described|mentioned|listed)" +
            ")"
    )

    fun isRefusal(note: String): Boolean = REFUSAL.containsMatchIn(note)

    fun isMetaAnswer(note: String): Boolean = META.containsMatchIn(note)

    /** True when the "note" is the answer's own field block — "ABV:", "DRINK:" — and no sentence. */
    fun isFieldBlock(note: String): Boolean = ExtractionAnswer.isFieldBlock(note)

    /** True when the sentence is about the search rather than about the wine. */
    fun isNotANote(note: String): Boolean = isRefusal(note) || isMetaAnswer(note)

    /** A four-digit year: a caveat that names one is pointing at the note it did keep. */
    private val YEAR = Regex("\\b(?:19|20)\\d{2}\\b")

    /**
     * A caveat saying the pages hold no description of the wine, whatever NOTE came with it.
     *
     * 1.2.75 saved "This wine is sourced from the Gamache Vineyard in Washington. It is crafted
     * to showcase the specific characteristics of this site." — 145 characters, no meta phrase
     * inside it, so the note guard passed it — under the model's own caveat that the search
     * results "do not provide tasting notes or technical details". The answer disowned its note
     * and the app kept it anyway, credited to a page the model had not used.
     */
    private val NO_DESCRIPTION = Regex(
        "(?i)(" +
            "\\b(no|any) (specific |published |available |usable |real )?" +
            "(tasting|flavour|flavor|sensory|descriptive) " +
            "(notes?|text|details?|information|description)" +
            "|\\b(do not|does not|did not|don't|doesn't) " +
            "(provide|contain|include|offer|give|carry|have)" +
            ".{0,40}(tasting|flavour|flavor|sensory|descriptive|description|detail|notes?)" +
            "|\\b(confirms?|confirming) (only )?the existence" +
            ")"
    )

    /**
     * Whether a caveat says the pages described nothing. A caveat that names a year does not: it
     * is pointing at the note it kept — "the note is from the 2024 rather than the 2023" — which
     * is the note the producer's own site exists to bring back, and deleting it would undo the
     * very thing that stepped in.
     */
    fun caveatDisownsNotes(caveat: String): Boolean {
        if (caveat.isBlank()) return false
        if (YEAR.containsMatchIn(caveat)) return false
        return NO_DESCRIPTION.containsMatchIn(caveat)
    }

    /** Whether a lookup's answer may be saved: the note is a note, and its caveat does not disown it. */
    fun usableAnswer(note: String, caveat: String): Boolean =
        usable(note) && !caveatDisownsNotes(caveat)

    /** Whether a lookup's note may be saved at all. */
    fun usable(note: String): Boolean =
        note.trim().length >= MIN_NOTE && !isFieldBlock(note) && !isNotANote(note)
}
