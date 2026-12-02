package com.wineverdict.app.ai

/**
 * The labelled block the lookup asks for, read as fields rather than as prose.
 *
 * `extractPrompt` asks for eleven labelled lines — MATCH, NOTE, ABV, DRINK, COUNTRY, REGION,
 * APPELLATION, GRAPES, TAGS, SOURCES, CAVEAT — and the reader takes them one at a time. The NOTE
 * read used to stop only at ABV, TAGS, SOURCES or CAVEAT, so an answer that left NOTE empty and
 * printed the rest of the block under it was read as a note made of the labels themselves:
 * "ABV:\nDRINK:\nCOUNTRY:\nREGION:\nAPPELLATION:\nGRAPES:". That is 52 characters, so it cleared the
 * length rule, and in 1.2.72 one was saved as the 2023 Viognier's reference note with eight pages
 * credited to it and "Saved from 8 pages" printed under it.
 *
 * So a section ends at the next label of the whole block, and [isFieldBlock] names the shape that
 * is only labels — for the repair of a record already saved that way, which has to agree with the
 * lookup about what is not a note.
 */
internal object ExtractionAnswer {

    /** Every label the extract prompt asks for, in the order it asks. */
    private val LABELS = listOf(
        "MATCH", "NOTE", "ABV", "VINTAGE", "DRINK", "COUNTRY", "REGION", "APPELLATION",
        "GRAPES", "TAGS", "SOURCES", "CAVEAT"
    )

    /** The start of the next label line, which is where a section stops. */
    private val NEXT_LABEL = Regex(
        "(?m)^[ \\t]*(?:" + LABELS.joinToString("|") + ")[ \\t]*:"
    )

    /** The model's own account of a different wine is not a note about this one. */
    private val MATCH_NO = Regex("(?im)^[ \\t]*MATCH[ \\t]*:[ \\t]*(?:no|false)\\b")

    /**
     * Whether the answer says its pages describe a different wine. That is a judgement about the
     * pages rather than a thin answer, so the lookup stops on it instead of asking the same web a
     * second time.
     */
    fun refused(raw: String): Boolean = MATCH_NO.containsMatchIn(raw)

    /**
     * What the answer put under NOTE: empty when it says it is another wine, empty when NOTE is
     * empty and the next line is simply the next label, and the sentences otherwise — a note
     * wrapped over two lines keeps both.
     */
    fun note(raw: String): String {
        if (refused(raw)) return ""
        val start = Regex("(?im)^[ \\t]*NOTE[ \\t]*:").find(raw) ?: return ""
        val rest = raw.substring(start.range.last + 1)
        val end = NEXT_LABEL.find(rest)?.range?.first ?: rest.length
        return rest.substring(0, end).trim()
    }

    /**
     * A block that is nothing but the answer's own labels: "ABV:" with nothing after it, then
     * "DRINK:", and so on. Two lines at least, and no prose among them — a note that merely opens
     * with a labelled line is still a note.
     */
    fun isFieldBlock(text: String): Boolean {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return false
        return lines.all { line ->
            val colon = line.indexOf(':')
            colon > 0 &&
                line.substring(colon + 1).isBlank() &&
                line.substring(0, colon).trim().uppercase() in LABELS
        }
    }
}
