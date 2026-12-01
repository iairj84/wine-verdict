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
        val matched = wines.mapNotNull { wine ->
            val key = WORD.findAll(wine.title.lowercase())
                .map { it.value }
                .filter { it.length >= 4 && it.any { char -> !char.isDigit() } }
                .distinct()
                .toList()
            if (key.size < 2 || !spoken.containsAll(key)) null else wine to key
        }
        // A word two bottles share says nothing about which of them a sentence is about: two vintages
        // of one cuvée share every word, so ordering on "Viognier" put the 2023 above the 2021 the
        // answer had named first. Order on a word only this bottle has, and a vintage pair on its own
        // year instead.
        val shared = matched.flatMap { (_, key) -> key }.groupingBy { it }.eachCount()
        return matched.map { (wine, key) ->
            val own = key.filter { shared[it] == 1 }
            val year = wine.vintage?.toString()?.takeIf { spoken.contains(it) }
            val at = when {
                own.isNotEmpty() -> own.minOf { text.indexOf(it) }
                year != null -> text.indexOf(year)
                else -> key.minOf { text.indexOf(it) }
            }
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
