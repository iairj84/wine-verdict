package com.wineverdict.app.data

import com.wineverdict.app.ai.SourcedNotes
import com.wineverdict.app.model.Wine

/**
 * What a web lookup adds to a bottle still in the hand.
 *
 * A front label prints the producer, the variety and sometimes the place. It does not print the ABV
 * — that is the back label — and it carries no tasting notes at all, so the scan card could only say
 * "ABV unknown — check the label" and describe the wine from the model's general knowledge. The app
 * already knows how to read published pages, and a bottle in a shop is the one moment that lookup is
 * worth paying for.
 *
 * Two rules, and both keep the label's authority: a figure the label printed is never replaced by
 * one a page printed, and a figure the page printed is never passed off as the label's.
 */
object ScanWeb {

    /** Outside this a printed "ABV" is a volume, a lot code or a vintage, not a table wine. */
    private const val MIN_ABV = 4.0
    private const val MAX_ABV = 22.0

    /**
     * The wine the card should judge: the label's own ABV wins, and a blank one takes the published
     * figure when a page stated one. Nothing else on the record moves — the note stays where it is
     * until the user saves it on the bottle's own page.
     */
    fun withPublished(wine: Wine, found: SourcedNotes?): Wine {
        if (wine.alcohol != null) return wine
        val abv = found?.alcohol?.takeIf { it in MIN_ABV..MAX_ABV } ?: return wine
        return wine.copy(alcohol = abv)
    }

    /** "From the web · cellartracker.com", or blank when the answer cited no page. */
    fun sourceLine(found: SourcedNotes?): String {
        val sources = found?.sources.orEmpty().filter { it.isNotBlank() }
        if (sources.isEmpty()) return ""
        val hosts = AskSources.sourceHosts(sources.joinToString(" "))
        return if (hosts.isBlank()) "" else "From the web \u00b7 $hosts"
    }

    /**
     * The drinking window the pages gave, when they gave one.
     *
     * Shown on the card and never written to the record: a window without a source is deliberately
     * absent everywhere else, and this line is the page's claim, not the app's.
     */
    fun windowLine(found: SourcedNotes?): String? {
        val from = found?.drinkFrom
        val to = found?.drinkTo
        return when {
            from != null && to != null && from <= to -> "Drink $from\u2013$to, per the pages."
            from != null && to == null -> "Ready from $from, per the pages."
            from == null && to != null -> "Best by $to, per the pages."
            else -> null
        }
    }
}
