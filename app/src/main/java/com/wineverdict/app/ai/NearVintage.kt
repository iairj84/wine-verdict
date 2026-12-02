package com.wineverdict.app.ai

import com.wineverdict.app.model.Wine

/**
 * Another vintage's figure, read straight out of a search result.
 *
 * The year-less pass cannot rely on the model alone. A snippet that reads "Artesa Tempranillo 2017
 * Technical Sheet ... 14.5% vol" already states the answer, and a model that decides the pages are
 * "not the 2020 vintage" writes a refusal instead — which is what the 1.2.80 card showed while the
 * figure sat in the result text. So the result line is read here first: the year the snippet prints
 * beside the figure is the year the figure belongs to, and only a result that names this producer
 * and this cuvée is allowed to speak.
 *
 * Nothing is ever attached to the bottle's own vintage without being the bottle's own figure: a
 * sheet of the same year is this bottle's number and needs no caveat, while a neighbouring year's
 * figure is never passed off as this label's. A fact that cannot be tied to a year is not a fact
 * about a sheet, and the card says which year it read or says nothing.
 */
internal object NearVintage {

    /** A figure and the year of the sheet that printed it. */
    data class Printed(val vintage: Int, val alcohol: Double)

    /**
     * The ways a technical sheet prints the figure: "14.5% vol", "13,5 %", "ALC 13.5% BY VOL",
     * "Alcohol by volume: 14.1". The unit word is what makes a percentage an ABV — without it
     * "100% Tempranillo" and "5% new oak" are numbers about something else.
     */
    private val FIGURES = listOf(
        Regex(
            "(?i)(\\d{1,2}(?:[.,]\\d{1,2})?)\\s*%\\s*(?:by\\s*)?(?:vol(?:ume)?|alc(?:ohol)?|abv)"
        ),
        Regex(
            "(?i)(?:alc(?:ohol)?|abv)\\s*(?:by\\s*vol(?:ume)?)?\\s*[:.]?\\s*" +
                "(\\d{1,2}(?:[.,]\\d{1,2})?)\\s*%?"
        ),
        Regex(
            "(?i)(?:vol(?:ume)?|alc(?:ohol)?|abv)\\s*[:.]?\\s*" +
                "(\\d{1,2}(?:[.,]\\d{1,2})?)\\s*%"
        )
    )

    private val YEAR = Regex("\\b(19|20)\\d{2}\\b")

    /** How far apart a year and a figure may sit in one result and still describe each other. */
    private const val BESIDE = 120

    /**
     * The first result that prints another vintage's figure for this bottling, as a lookup answer.
     *
     * A hit has to carry the bottle's own words ([PageChoice.names]) — a shelf of other producers'
     * tech sheets is not evidence — and the figure has to sit beside a year that is not this
     * bottle's. The answer carries no note: flavour moves with the year, so a neighbouring sheet
     * supplies the figure and the sentence that says where it came from, nothing else.
     *
     * [pages] is the body text the caller already read for these hits, by URL. A tech sheet's
     * figure sits in the sheet rather than the snippet — the snippet is the vineyard paragraph —
     * so without the page behind it the figure is not there to find.
     *
     * The bottle's own year is the best answer of all: a shop page or its own tech sheet that
     * prints the vintage beside the figure is this bottle's number, and it carries no caveat.
     */
    fun printed(
        wine: Wine,
        hits: List<WebLookup.Hit>,
        pages: Map<String, String> = emptyMap()
    ): SourcedNotes? {
        val named = minOf(2, PageChoice.terms(wine).size)
        if (named == 0) return null
        for (hit in PageChoice.ordered(hits, wine)) {
            if (PageChoice.names(hit, wine) < named) continue
            val text = buildString {
                append(hit.title).append(' ').append(hit.snippet)
                pages[hit.url]?.let { append('\n').append(it) }
            }
            val fact = printedIn(text, wine.vintage) ?: continue
            val own = fact.vintage == wine.vintage
            return SourcedNotes(
                notes = "",
                tags = emptyList(),
                sources = listOf(hit.url),
                caveat = if (own) "" else "The technical sheet is the ${fact.vintage} vintage, not this bottle's.",
                alcohol = fact.alcohol,
                fromVintage = if (own) null else fact.vintage
            )
        }
        return null
    }

    /**
     * The figure in one line of result text, with the year printed beside it.
     *
     * A page that lists six vintages must not lend the 2016 figure to 2017, so a year and a figure
     * are only paired when they are close together ([BESIDE]). This bottle's own year wins when
     * the page prints it beside the figure — that is the bottle's number, not a neighbour's — and
     * otherwise the closest year that is not this bottle's owns it. No year beside the figure
     * means no fact: an unattributable number is exactly what this app refuses to print.
     */
    fun printedIn(text: String, ownVintage: Int?): Printed? {
        val figures = FIGURES
            .flatMap { regex ->
                regex.findAll(text).mapNotNull { match ->
                    val value = match.groupValues[1].replace(',', '.').toDoubleOrNull()
                    value?.takeIf { it in 4.0..22.0 }?.let { match.range.first to it }
                }
            }
            .distinctBy { it.first }
            .sortedBy { it.first }
        if (figures.isEmpty()) return null
        val years = YEAR.findAll(text)
            .mapNotNull { match -> match.value.toIntOrNull()?.let { it to match.range.first } }
            .distinctBy { it.second }
            .toList()
        if (years.isEmpty()) return null
        val beside = figures
            .flatMap { (at, abv) -> years.map { (year, yearAt) -> Triple(kotlin.math.abs(at - yearAt), year, abv) } }
            .filter { it.first <= BESIDE }
        if (beside.isEmpty()) return null
        val own = ownVintage?.let { mine -> beside.filter { it.second == mine }.minByOrNull { it.first } }
        val best = own ?: beside.minByOrNull { it.first }!!
        return Printed(best.second, best.third)
    }

    /**
     * The best the year-less pass has: the model's answer when it named a year and a stable fact,
     * otherwise the figure read straight from the results.
     *
     * The model's answer wins when it has something this pass wants — the place or the grapes as
     * well as the figure — and only the same year's figure may be attached to it. A refusal names
     * no year, so it is not an answer at all here: the snippet behind it is.
     */
    fun settled(wine: Wine, answer: SourcedNotes?, printed: SourcedNotes?): SourcedNotes? {
        if (answer != null && namesAnotherYear(wine, answer)) {
            return if (
                answer.alcohol == null && printed != null && printed.fromVintage == answer.fromVintage
            ) {
                answer.copy(alcohol = printed.alcohol)
            } else {
                answer
            }
        }
        return printed
    }

    /** Whether an extraction answer is about another vintage and carries a fact that does not drift. */
    fun namesAnotherYear(wine: Wine, answer: SourcedNotes): Boolean =
        answer.fromVintage != null && answer.fromVintage != wine.vintage &&
            (answer.alcohol != null || answer.appellation.isNotBlank() || answer.grapes.isNotEmpty())
}
