package com.wineverdict.app.data

import com.wineverdict.app.model.Wine
import com.wineverdict.app.model.WineType

/**
 * What a bottle of this kind almost always is, for the facts a front label never prints.
 *
 * A front label carries the producer, the variety and sometimes the place. It carries no ABV — that
 * is the back label, and often not even there — and it never carries residual sugar or a tasting
 * note. Judging a shop bottle on those three absences is what made the card read as a list of
 * unknowns: "ABV unknown", "residual sugar is not on the label", "no savoury signal on the label".
 * None of those is a fact about the wine; they are facts about the label.
 *
 * So this is the app's own answer, and it says so: a Napa red is 13.8–14.5% because Napa reds are,
 * a still table wine is dry because it is, and a Port is not. The figures are ranges, not numbers,
 * and every line that uses one prints "usually" — a typical is never passed off as the bottle's
 * own reading. The lookup still runs first and still wins: a page that prints 14.1% replaces the
 * range entirely.
 *
 * The one thing this cannot supply is style. Whether a wine is herbal, peppery or savoury is not a
 * property of its colour or its region, so the style gate reads the note — the published one, or
 * the model's own — and says nothing at all when neither carries a signal.
 */
data class TypicalBottle(
    /** The ABV this colour, grape and place almost always carry, or null when even that is a guess. */
    val abv: ClosedFloatingPointRange<Double>? = null,
    /** The sugar a still table wine almost always carries; null where sweetness is the point. */
    val sugarGL: Double? = null
) {
    companion object {

        /** A dry table wine, as nearly every still wine is: a couple of grams, never zero. */
        private const val STILL_SUGAR = 2.5

        /** Ordered: the first band whose words appear in the record wins, so specific beats broad. */
        private data class Band(val words: List<String>, val low: Double, val high: Double)

        private val RED = listOf(
            Band(listOf("pinot noir", "burgundy", "willamette", "oregon", "volnay", "gevrey"), 12.8, 13.8),
            Band(listOf("napa", "sonoma", "california", "paso robles", "santa barbara", "santa cruz"), 13.8, 14.5),
            Band(listOf("united states", "usa", "washington", "columbia valley"), 13.5, 14.5),
            Band(listOf("barolo", "barbaresco", "brunello", "montalcino", "amarone", "zinfandel"), 14.2, 15.0),
            Band(listOf("australia", "barossa", "mclaren", "shiraz", "adelaide"), 14.0, 14.8),
            Band(listOf("bordeaux", "cabernet", "merlot", "left bank", "pauillac", "margaux"), 13.0, 14.0),
            Band(listOf("rhone", "rhône", "syrah", "grenache", "chateauneuf", "châteauneuf"), 13.5, 14.5),
            Band(listOf("spain", "rioja", "ribera", "priorat", "tempranillo", "garnacha"), 13.5, 14.5),
            Band(listOf("italy", "tuscany", "chianti", "piedmont", "sangiovese", "nebbiolo"), 13.5, 14.5),
            Band(listOf("argentina", "chile", "malbec", "mendoza"), 13.5, 14.5),
            Band(listOf("south africa", "stellenbosch", "pinotage"), 13.5, 14.5)
        )

        private val WHITE = listOf(
            Band(listOf("riesling", "mosel", "rheingau", "pfalz", "wachau", "kamptal"), 11.0, 12.5),
            Band(listOf("sauvignon", "marlborough", "new zealand", "sancerre", "pouilly"), 12.5, 13.5),
            Band(listOf("chardonnay", "chablis", "burgundy", "meursault", "puligny"), 12.5, 13.5),
            Band(listOf("gruner", "grüner", "albarino", "albariño", "verdejo", "muscadet", "picpoul"), 11.5, 12.5),
            Band(listOf("viognier", "marsanne", "roussanne", "condrieu"), 13.0, 14.0),
            Band(listOf("united states", "usa", "california", "napa", "sonoma"), 13.0, 14.0)
        )

        private val SWEET_WORDS = listOf(
            "off-dry", "off dry", "demi-sec", "demi sec", "feinherb", "sweet", "auslese",
            "beerenauslese", "trockenbeerenauslese", "ice wine", "icewine", "vendange tardive"
        )

        /**
         * The typicals for one record, from what the label itself printed: its colour, its grape,
         * its place and its name. No request is made — this is the app's own knowledge, and it is
         * the fallback the lookup is run *before* rather than instead of.
         */
        fun of(wine: Wine): TypicalBottle {
            val text = buildString {
                append(wine.region).append(' ').append(wine.appellation).append(' ')
                append(wine.producer).append(' ').append(wine.name).append(' ')
                append(wine.grapes.joinToString(" ")).append(' ')
                // A note that says off-dry is the one thing that can stop a still wine being
                // called dry, so the record's own prose is part of what is read.
                append(wine.expertNotes).append(' ').append(wine.myNotes).append(' ')
                wine.flavorTags.forEach { append(it).append(' ') }
            }.lowercase()

            val abv = when (wine.type) {
                WineType.SPARKLING -> 12.0..12.5
                WineType.ROSE -> 12.0..13.5
                WineType.ORANGE -> 12.0..13.5
                WineType.DESSERT -> 12.0..14.5
                WineType.FORTIFIED -> 18.0..20.5
                WineType.WHITE -> band(WHITE, text) ?: (12.0..13.5)
                WineType.RED -> band(RED, text) ?: (13.0..14.5)
            }

            // Sweetness is the one thing a colour does not settle: a dessert or fortified style is
            // not dry, and a note that says off-dry is not dry either. Everything else is table
            // wine, and table wine is dry.
            val sweet = wine.type == WineType.DESSERT || wine.type == WineType.FORTIFIED ||
                SWEET_WORDS.any { it in text }
            val sugar = if (sweet) null else STILL_SUGAR

            return TypicalBottle(abv = abv, sugarGL = sugar)
        }

        private fun band(bands: List<Band>, text: String): ClosedFloatingPointRange<Double>? =
            bands.firstOrNull { band -> band.words.any { it in text } }?.let { it.low..it.high }
    }
}
