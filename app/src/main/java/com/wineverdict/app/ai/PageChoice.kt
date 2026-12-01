package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine

/**
 * Which of a search's pages the lookup reads the body of, and in what order.
 *
 * The engine ranks a query about one bottling by how well it matches the words asked for, and the
 * words asked for are "… tasting notes" and "… tech sheet". So a Viognier search comes back with
 * pages about *other* Viogniers, a producer's tech sheets as PDFs, and the one page about this
 * wine somewhere among them. Read in engine order, the two bodies that were read described
 * something else — which is how a 2023 Prospice Viognier came back with a caveat about a Gramercy
 * tech sheet, and how a bottle with reviews on CellarTracker read as undocumented.
 *
 * So the bodies that get read are the ones whose title, address or snippet carry the bottle's own
 * distinctive words — the producer and the cuvée — with ties left in the engine's order. Nothing is
 * dropped that the engine found: every hit still contributes its title and snippet to the evidence.
 */
internal object PageChoice {

    /**
     * Words that appear in wine names and page titles without saying which wine it is: a shop's
     * "2021 Reserve Red Wine" carries three of them and names nothing.
     */
    private val GENERIC = setOf(
        "wine", "wines", "vineyard", "vineyards", "estate", "cellars", "cellar", "winery",
        "reserve", "tasting", "notes", "tech", "sheet", "the", "and", "with", "from"
    )

    /** The words that name this bottle: long, distinctive ones from its producer and its cuvée. */
    fun terms(wine: Wine): List<String> =
        (wine.producer + " " + wine.name)
            .split(Regex("[^0-9A-Za-z\u00C0-\u00FF]+"))
            .map { PlaceScout.fold(it) }
            .filter { it.length >= 5 && it !in GENERIC }
            .distinct()
            .take(8)

    /** How many of the bottle's own words a hit carries in its title, address or snippet. */
    fun names(hit: WebLookup.Hit, wine: Wine): Int {
        val page = PlaceScout.fold("${hit.title} ${hit.url} ${hit.snippet}")
        return terms(wine).count { page.contains(it) }
    }

    /**
     * The hits in the order their bodies should be read: the ones that name the wine first, the
     * engine's own order kept between equals.
     */
    fun ordered(hits: List<WebLookup.Hit>, wine: Wine): List<WebLookup.Hit> =
        hits.sortedByDescending { names(it, wine) }

    /**
     * How many of the bottle's words a page has to carry before it is about this bottle rather
     * than its grape. "2023 Viognier" is one — a shelf of other producers' Viogniers — while
     * "Prospice Gamache Vineyard Viognier" is three.
     */
    private const val NAMES_THIS_BOTTLE = 2

    /**
     * Whether any of the pages says the wine's name. False means the search never found the bottle,
     * and no page can be asked to have described it.
     */
    fun namesAny(hits: List<WebLookup.Hit>, wine: Wine): Boolean =
        hits.any { names(it, wine) >= NAMES_THIS_BOTTLE }
}
