package com.wineverdict.app.data

import com.wineverdict.app.model.Wine

/**
 * The bottles an Ask answer names, and the reference note each one actually carries.
 *
 * A chat answer is prose, so the only thing the app can check it against is which bottles it names.
 * The prompt tells the model to copy a bottle's name from its line as it stands, but it reorders one
 * often enough — "2022 Propisce Syrah Les Collines Vineyard" for "2022 Syrah Les Collines Vineyard ·
 * Propisce" — that an exact match would cite nothing, so a title is matched on its words instead.
 *
 * What comes back is the record's line and never the model's, which is the point. An answer that
 * says "savory notes of green pepper and smoked meats" about a bottle whose note reads pipe tobacco
 * and wet stone is printed next to that note: the reader can see which words were published and
 * which were the grape talking.
 */
object AskSources {

    /** One bottle an answer named, with the record's line for it. Blank fields mean the record is. */
    data class Cited(val title: String, val note: String, val from: String)

    /** A plan names several bottles; a pick names one or two. Past this the block is a wall. */
    private const val MAX = 4

    private val WORD = Regex("[\\p{L}\\p{N}]+")

    /**
     * The bottles [answer] names, in the order it names them.
     *
     * A title is matched on its words of four letters or more — all of them, in any order. Short
     * words ("de", "les", the "·" separator) are ignored, and so is the vintage: a title with fewer
     * than two such words ("2022 Syrah") never matches, because that is a grape and not a bottle,
     * and it would put a note under any answer that happens to say the word.
     */
    fun cited(answer: String, wines: List<Wine>, limit: Int = MAX): List<Cited> {
        if (answer.isBlank()) return emptyList()
        val text = answer.lowercase()
        val spoken = WORD.findAll(text).map { it.value }.toSet()
        return wines.mapNotNull { wine ->
            val key = WORD.findAll(wine.title.lowercase())
                .map { it.value }
                .filter { it.length >= 4 && it.any { char -> !char.isDigit() } }
                .distinct()
                .toList()
            if (key.size < 2 || !spoken.containsAll(key)) return@mapNotNull null
            // Where the answer first places the longest word: that is the bottle's real position in
            // it. The vintage starts most titles, so keying on it would tie every hit at character 0.
            val at = text.indexOf(key.maxByOrNull { it.length } ?: key.first())
            at to wine
        }
            .sortedBy { (at, _) -> at }
            .take(limit)
            .map { (_, wine) ->
                Cited(
                    title = wine.title,
                    note = wine.expertNotes.trim(),
                    from = if (wine.expertNotes.isBlank() || wine.notesSource.isBlank()) {
                        ""
                    } else {
                        "From the web \u00b7 ${sourceHosts(wine.notesSource)}"
                    }
                )
            }
    }

    /** The host of each page a note was read from, distinct: "wine-searcher.com · owenbargreen.com". */
    fun sourceHosts(sources: String): String =
        sources.split(' ', '\n')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { url -> runCatching { java.net.URI(url).host }.getOrNull() ?: url }
            .distinct()
            .joinToString(" \u00b7 ")
}
