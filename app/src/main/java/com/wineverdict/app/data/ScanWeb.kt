package com.wineverdict.app.data

import com.wineverdict.app.ai.SourcedNotes
import com.wineverdict.app.model.Wine

/**
 * What a web lookup adds to a bottle still in the hand.
 *
 * A front label prints the producer, the variety and sometimes the place. It does not print the ABV
 * — that is the back label — and it carries no tasting notes at all, so a shop scan used to read the
 * whole bottle off the web and then keep only the number. The lookup already answers everything the
 * bottle page would ask for — the note with its pages, the flavour words, the ABV, the drinking
 * window, the place and the grapes — so the draft takes all of it, and the bottle's own page never
 * pays for the same lookup twice.
 *
 * Two rules, and both keep the label's authority: a fact the label printed is never replaced by one
 * a page printed, and a page's number is never passed off as the label's. The figure keeps the one
 * rule every other save uses ([DetailsBackfill.acceptable]), so the scan cannot store an ABV the
 * bottle page would refuse.
 */
object ScanWeb {

    /**
     * The wine the card should judge, and the draft Review hands the editor: the label's own facts
     * win, and every blank the lookup answered is filled — note, pages, flavour words, ABV,
     * drinking window, place and grapes — with the stamps that say it was looked up. A miss stamps
     * the blanks it checked and changes nothing else, so the backfill job knows there is nothing
     * left to ask, and the bottle page shows the scan's own prose rather than asking again.
     */
    fun withFound(wine: Wine, found: SourcedNotes?, now: Long = System.currentTimeMillis()): Wine {
        if (found == null) return wine
        return wine.withDetails(found, DetailsBackfill.acceptable(found.alcohol), now)
    }

    /**
     * The ABV line, and which year it came from when that is not this bottle's.
     *
     * A 2020 label with no pages of its own is judged on the 2017 tech sheet's figure, and the card
     * has to say so: the number is the bottle's, the sheet it was read from is not. When the pages
     * described the vintage in the hand, the line says the smaller thing it can prove.
     */
    fun abvLine(found: SourcedNotes?): String? {
        val abv = found?.alcohol ?: return null
        val printed = String.format(java.util.Locale.US, "%.1f", abv)
        return found.fromVintage
            ?.let { "ABV $printed% — the $it tech sheet, not this label." }
            ?: "ABV $printed% — read from a published page, not the label."
    }

    /** "From the web · cellartracker.com", or blank when the answer cited no page. */
    fun sourceLine(found: SourcedNotes?): String {
        val sources = found?.sources.orEmpty().filter { it.isNotBlank() }
        if (sources.isEmpty()) return ""
        val hosts = AskSources.sourceHosts(sources.joinToString(" "))
        return if (hosts.isBlank()) "" else "From the web \u00b7 $hosts"
    }

    /**
     * The drinking window the pages gave, when they gave one. Shown on the card beside the
     * sourced window the draft carries: that one is stamped with its pages, this line is the
     * page's claim in words.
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
