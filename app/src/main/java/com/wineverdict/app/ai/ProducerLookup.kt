package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine

/**
 * The producer's own page, found before the general web is asked.
 *
 * A tech sheet names the bottling, prints the ABV and describes the wine in the producer's own
 * words — nothing else on the web is closer to the bottle. So the lookup asks for it first and
 * reads the pages that look like the producer's own before anything else. Score is what orders
 * the hits: how many of the producer's long words the page's host carries. Ties keep the
 * engine's order, so a retailer the engine ranked first is still read when no producer page
 * answered.
 */
internal object ProducerLookup {

    /** The query that finds the producer's own page for this bottling. */
    fun query(wine: Wine): String = buildList {
        if (wine.producer.isNotBlank()) add(wine.producer)
        if (wine.name.isNotBlank()) add(wine.name)
        wine.vintage?.let { add(it.toString()) }
        add("tech sheet")
    }.joinToString(" ")

    /**
     * The same bottling with the year left out, for the second pass on a wine whose own year has
     * no pages.
     *
     * A tech sheet is written per vintage, and the newest is often the one that is not published
     * yet while the two before it are: the 2020 Artesa Tempranillo had no page of its own, and its
     * 2016 and 2017 sheets printed the ABV, the place and the grapes. Dropping the year is what
     * surfaces them; the answer still has to say which year it read, and its note is never taken.
     */
    fun nearQuery(wine: Wine): String = buildList {
        if (wine.producer.isNotBlank()) add(wine.producer)
        if (wine.name.isNotBlank()) add(wine.name)
        add("tech sheet")
    }.joinToString(" ")

    /**
     * How strongly a URL looks like the producer's own page: the count of its long words the
     * host carries, so domaine-serene.com scores for "Domaine Serene" and a shop scores nothing.
     * Short words ("du", "de", "la") are ignored — they match everywhere and prove nothing.
     */
    fun hostScore(url: String, producer: String): Int {
        val host = hostOf(url)?.filter { it.isLetterOrDigit() }.orEmpty()
        if (host.isEmpty()) return 0
        return PlaceScout.fold(producer)
            .split(Regex("\\s+"))
            .map { it.filter(Char::isLetterOrDigit) }
            .filter { it.length >= 4 }
            .distinct()
            .count { host.contains(it) }
    }

    /** The host a URL names, lowercased and without its www. Null when the URL has none. */
    fun hostOf(url: String): String? = runCatching { java.net.URI(url).host }.getOrNull()
        ?.lowercase()
        ?.removePrefix("www.")
        ?.trim('.')
        ?.takeIf { it.contains('.') }

    /**
     * Whether a page's host is the producer's own, allowing for a misspelled record.
     *
     * A label read off a photograph can transpose two letters — "Propisce" for Prospice — and a
     * host has to be compared to that without a hand-written alias for every winery. So the host's
     * label is stripped of the words a winery puts in its domain (wines, winery, vineyards),
     * accents and punctuation, and compared to the producer's own name by edit distance, with a
     * budget of two letters from eight upward and one below. "propisce" to "prospice" is one
     * transposition; "propisce" to "vivino" or "cellartracker" is not close at all.
     */
    fun resembles(url: String, producer: String): Boolean {
        val host = hostOf(url) ?: return false
        val name = PlaceScout.fold(producer).filter(Char::isLetterOrDigit)
        if (name.length < 4) return false
        val allowed = if (name.length >= 8) 2 else 1
        val labels = host.split('.').filter { it.isNotBlank() }
        if (labels.any { within(trimmed(it), name, allowed) }) return true
        return within(trimmed(labels.joinToString("")), name, allowed)
    }

    /** The producer's own site, asked about this cuvée: the last place a sentence can come from. */
    fun siteQuery(wine: Wine, host: String): String = buildList {
        if (host.isNotBlank()) add("site:$host")
        if (wine.name.isNotBlank()) add(wine.name)
        else if (wine.producer.isNotBlank()) add(wine.producer)
    }.joinToString(" ")

    /** The words a winery puts in its domain without saying which winery it is. */
    private val HOST_WORDS =
        listOf("vineyards", "vineyard", "cellars", "winery", "wines", "wine", "estate", "the")

    private fun trimmed(label: String): String =
        HOST_WORDS.fold(label) { acc, word -> acc.removeSuffix(word) }

    private fun within(label: String, name: String, allowed: Int): Boolean {
        if (label.isEmpty()) return false
        if (label == name) return true
        if (kotlin.math.abs(label.length - name.length) > allowed) return false
        return distance(label, name) <= allowed
    }

    /** Levenshtein distance with adjacent transposition counted as one, as a reader would. */
    private fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in d.indices) d[i][0] = i
        for (j in d[0].indices) d[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
                }
            }
        }
        return d[a.length][b.length]
    }
}
