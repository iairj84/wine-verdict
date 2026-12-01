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
     * How strongly a URL looks like the producer's own page: the count of its long words the
     * host carries, so domaine-serene.com scores for "Domaine Serene" and a shop scores nothing.
     * Short words ("du", "de", "la") are ignored — they match everywhere and prove nothing.
     */
    fun hostScore(url: String, producer: String): Int {
        val host = runCatching { java.net.URI(url).host }.getOrNull()
            ?.lowercase()
            ?.removePrefix("www.")
            ?.filter { it.isLetterOrDigit() }
            .orEmpty()
        if (host.isEmpty()) return 0
        return PlaceScout.fold(producer)
            .split(Regex("\\s+"))
            .map { it.filter(Char::isLetterOrDigit) }
            .filter { it.length >= 4 }
            .distinct()
            .count { host.contains(it) }
    }
}
