package com.wineverdict.app.data

import com.wineverdict.app.model.Wine
import com.wineverdict.app.model.WineType
import java.util.Locale

/**
 * The four gates the user authored, in his order, and the one place they are evaluated.
 *
 * The generated profile used to render two of them — "G1 sweetness" and "G3 alcohol" — because the
 * ids had kept the numbering of the hand-built file it replaced while the rows between them were
 * dropped. The gap was the evidence: G2 Place and G4 Style words had been lost. Ids and titles are
 * fixed here so a later refactor cannot renumber them again, and [GateRegistry] is the only list
 * the profile table and the engine read: a gate cannot be missing from one and present in the other.
 *
 * The vocabulary is a keyword list, not a database. An appellation that is not listed is
 * [GateVerdict.UNKNOWN] — it never defaults to a pass, which is what keeps the gate honest on a
 * record that only says "Spain".
 */
enum class GateId(val title: String) {
    G1_ALCOHOL("G1 Alcohol"),
    G2_PLACE("G2 Place"),
    G3_DRY("G3 Dry"),
    G4_STYLE("G4 Style words")
}

/**
 * A hard gate has no allowance: a bottle that fails one is not offered. A soft gate may be broken
 * only with a stated reason, and it is where a user's allowance (spice with an off-dry wine) lives.
 */
enum class Severity { HARD, SOFT }

/**
 * Where the bottle is being judged, which is not the same question twice.
 *
 * [PURCHASE] is the shelf, the wine list and the decision to buy: a hard gate there is a limit, and
 * it is the whole point of having one. [OWNED] is a bottle already in the cellar: the money is
 * spent and the glass is in front of you, so a hard gate it crosses is a reason not to buy another,
 * never a reason to refuse the one you have. It still stands when something else in the profile
 * fails — a jammy, over-alcohol bottle is not saved by having been bought.
 */
enum class GateScope { PURCHASE, OWNED }

/**
 * PASS, CONDITIONAL, FAIL and UNKNOWN — four values, not a boolean.
 *
 * A [CONDITIONAL] is a pass that must print its basis ("14.2%, cool site, and there's food"). It is
 * never promoted silently to [PASS], because the number that needed the allowance is the thing the
 * answer has to say out loud. [UNKNOWN] is not a pass either: an unlisted ABV keeps a bottle out of
 * the ranked picks rather than letting it through.
 */
enum class GateVerdict {
    PASS,
    CONDITIONAL,
    FAIL,
    UNKNOWN;

    val isPass: Boolean get() = this == PASS || this == CONDITIONAL
}

/** The ticket's name for the same four values; one enum, so no surface can drift from another. */
typealias Outcome = GateVerdict

/**
 * **Yours** — the user said it, or rated a bottle. **Ours** — derived: scaled, thresholded, or
 * negated from a rejection. **Guess** — no input at all. **Unknown** — not enough to say.
 *
 * This is computed from where the value came from, never typed next to a value. "None, please" is
 * Yours; the 4.0 g/L threshold the app derives from it is Ours, and it says so on the line.
 */
enum class Confidence(val label: String) {
    YOURS("Yours"),
    OURS("Ours"),
    GUESS("Guess"),
    UNKNOWN("Unknown")
}

/** A number and whose number it is. */
data class Threshold(val value: Double, val unit: String, val confidence: Confidence)

/**
 * One gate as it stands for one profile: the id, how hard it is, the number behind it (if any), and
 * the words the rendered table prints. [source] and [confidence] are part of the spec so the table
 * cannot be built by hand beside the engine.
 */
data class GateSpec(
    val id: GateId,
    val severity: Severity,
    val threshold: Threshold?,
    /** The "Test" column. */
    val test: String,
    val source: String,
    val confidence: Confidence
) {
    val title: String get() = id.title

    /** True when the user's own answer put a number behind this gate. */
    val configured: Boolean get() = threshold != null
}

/**
 * The facts a gate can see, separated from [Wine] so the rules can be exercised without a record.
 *
 * [vineyard] and [hasCoolSite] are signals derived from the record (a named vineyard in the bottle's
 * name, a cool-site word in its place or notes). They are not a place database: a bottle with no
 * signal stays unknown.
 */
data class GateRow(
    val abv: Double? = null,
    val appellation: String? = null,
    val vineyard: String? = null,
    val producer: String? = null,
    val priceUsd: Double? = null,
    val hasCoolSite: Boolean = false,
    val sugarGL: Double? = null,
    val description: String = "",
    /**
     * What this kind of wine almost always carries, when the record itself holds no number. Only a
     * shop card passes one ([TypicalBottle]): the gate then answers with the range and says
     * "usually", so a typical is never read as the bottle's own figure. Null keeps the old answer.
     */
    val abvTypical: ClosedFloatingPointRange<Double>? = null,
    /** The sugar a still table wine almost always carries; null when sweetness is the point. */
    val sugarTypical: Double? = null
) {
    companion object {
        private val COOL_SITE = listOf(
            "cool site", "cool-site", "cool climate", "atlantic", "altitude", "mountain",
            "slate", "schist", "northern"
        )
        private val VINEYARD = listOf("vineyard", "single vineyard", "vyd", "clos")

        fun of(wine: Wine, typical: TypicalBottle? = null): GateRow {
            val text = buildString {
                append(wine.expertNotes).append(' ').append(wine.myNotes)
                wine.flavorTags.forEach { append(' ').append(it) }
            }
            val haystack = (text + " " + wine.appellation + " " + wine.region + " " +
                wine.name + " " + wine.producer).lowercase()
            val name = (wine.name + " " + wine.appellation).lowercase()
            // A broad front label hides the place the wine actually comes from, and the record's
            // own prose — the lookup's note, or the model's knowledge of the bottle — usually
            // names it: Napa Valley on the glass, Carneros in the note. The gate is about
            // specificity, so it reads the narrower place when the label only gave the county.
            val labelPlace = wine.appellation.trim().ifBlank { null }
            val noted = notedPlace(text)
            val place = if (noted != null &&
                (labelPlace == null || labelPlace.lowercase() !in GateRegistry.SPECIFIC_PLACE)
            ) {
                noted
            } else {
                labelPlace
            }
            return GateRow(
                abv = wine.alcohol,
                appellation = place,
                vineyard = VINEYARD.firstOrNull { it in name }?.let { wine.name.trim() },
                producer = wine.producer.trim().ifBlank { null },
                priceUsd = wine.price,
                hasCoolSite = COOL_SITE.any { it in haystack },
                sugarGL = sugarOf(wine.type, text.lowercase()),
                description = text,
                abvTypical = typical?.abv,
                sugarTypical = typical?.sugarGL
            )
        }

        /**
         * The most specific place the record's prose names, when it names one. Read from the note
         * only: a place mentioned in the taste text is a claim about where the wine comes from,
         * and it is the one the front label could not make. Null when the prose names none.
         */
        private fun notedPlace(text: String): String? {
            val lower = text.lowercase()
            val token = GateRegistry.SPECIFIC_PLACE
                .sortedByDescending { it.length }
                .firstOrNull { it in lower } ?: return null
            return token.split(' ').joinToString(" ") { word ->
                word.replaceFirstChar { it.uppercaseChar() }
            }
        }

        /**
         * Residual sugar is almost never on a label, so this only answers when the record itself
         * says so: a dessert or fortified style, an "off-dry"/"demi-sec" note, or "bone dry".
         */
        private fun sugarOf(type: WineType, text: String): Double? = when {
            type == WineType.DESSERT || type == WineType.FORTIFIED -> 60.0
            listOf("off-dry", "off dry", "demi-sec", "demi sec", "feinherb",
                "touch of sweetness", "a little sweet").any { it in text } -> 9.0
            listOf("bone dry", "bone-dry").any { it in text } -> 1.0
            else -> null
        }
    }
}

/**
 * The dish on the table, when there is one. Only heat changes a gate's answer today.
 *
 * A dish has to reach the gate check, not just the prose: the 14.0–14.5% allowance and the spice
 * allowance for an off-dry wine only exist when the app knows there is food. Two things can name
 * one — the question the user just asked, and the standing food-context answer — and
 * [fromQuestion] reads the first.
 */
data class Dish(val name: String, val spicy: Boolean = false) {
    /** The words a conditional prints as its evidence. Never the generic "the food". */
    val label: String get() = name
    companion object {
        /** Words that mean heat is on the plate: the spice allowance turns on these. */
        private val HEAT = listOf(
            "spicy", "spice", "curry", "tikka", "masala", "chilli", "chili", "hot sauce",
            "sriracha", "kimchi", "harissa", "jerk", "buffalo", "mapo", "takeout", "takeaway"
        )

        /**
         * Foods a question can name. Used only to know that a dish exists — the rule is about food
         * being on the table, not about which food it is. Matched on word boundaries, so "price"
         * does not read as "rice".
         */
        private val FOOD = listOf(
            "chicken", "beef", "steak", "lamb", "pork", "fish", "salmon", "tuna", "prawn",
            "shrimp", "pasta", "pizza", "rice", "noodle", "soup", "stew", "salad", "cheese",
            "charcuterie", "mushroom", "burger", "taco", "roast", "grill", "barbecue", "bbq",
            "casserole", "sandwich", "egg", "tofu", "lentil", "bean", "sausage", "duck",
            "risotto", "paella", "dinner", "lunch", "supper", "meal"
        )

        private fun firstWord(text: String, words: List<String>): String? =
            words.firstOrNull { word -> Regex("\\b" + Regex.escape(word)).containsMatchIn(text) }

        /**
         * The dish a question names, or null when it names none. A question about a bottle on its
         * own ("what should I open tonight") has no food, and must not invent one.
         */
        fun fromQuestion(question: String): Dish? {
            val text = question.lowercase()
            val heat = firstWord(text, HEAT)
            val food = firstWord(text, FOOD)
            if (heat == null && food == null) return null
            return Dish(heat ?: food.orEmpty(), spicy = heat != null)
        }
    }
}

object GateRegistry {

    /** The authored order. Everything renders and evaluates in this order. */
    val order: List<GateId> = GateId.entries

    /** The pass line on the currently rendered profile, and the ceiling above it. */
    const val ABV_PASS_LINE = 14.0
    const val ABV_CEILING = 14.5

    /**
     * Cool, specific appellations. Deliberately short: an unlisted place is unknown, never a pass,
     * and this is not a substitute for an appellation database.
     */
    internal val SPECIFIC_PLACE = setOf(
        "penedès", "alt penedès", "priorat", "rias baixas", "getariako txakolina",
        "walla walla", "willamette", "howell mountain", "mayacamas range", "phinny hill",
        // The sub-appellations a broad label hides, and the ones a lookup names instead of the
        // county: cool sites and named places an appellation line can actually mean something by.
        "carneros", "los carneros", "sonoma coast", "russian river valley", "sonoma valley",
        "petaluma gap", "santa cruz mountains", "st. rita hills", "sta. rita hills",
        "santa maria valley", "santa lucia highlands", "anderson valley", "chalk hill",
        "dundee hills", "eola-amity hills", "ribbon ridge", "chehalem mountains",
        "chablis", "sancerre", "pouilly-fumé", "pouilly-fume", "meursault",
        "puligny-montrachet", "chassagne-montrachet", "gevrey-chambertin", "volnay",
        "nuits-saint-georges", "côte-rôtie", "cote-rotie", "cornas", "hermitage",
        "châteauneuf-du-pape", "chateauneuf-du-pape", "bandol", "barolo", "barbaresco",
        "montalcino", "etna", "bierzo", "valdeorras", "mosel", "rheingau", "wachau", "kamptal"
    )

    /** The exact fail list from the authored rules. Restrained vanilla and toast are wanted. */
    val STYLE_FAIL = listOf("jammy", "plush", "baked", "sweet oak", "fruit bomb", "easy drinking")

    /** The exact pass list. No additions: "vanilla" and "toast" are not here. */
    val STYLE_PASS = listOf("herbal", "peppery", "savory", "bright", "cool-site", "cool site", "neutral oak")

    /**
     * The four specs for one profile, in authored order. A threshold is present only when the user
     * gave the number; a gate with no number is still a spec, rendered honestly as unset.
     */
    fun specs(
        alcoholCeiling: Double? = null,
        sugarCeiling: Double? = null,
        sugarSource: String? = null
    ): List<GateSpec> = listOf(
        GateSpec(
            id = GateId.G1_ALCOHOL,
            // Hard only where the user typed a ceiling and gave no allowance for it.
            severity = if (alcoholCeiling != null) Severity.HARD else Severity.SOFT,
            threshold = alcoholCeiling?.let { Threshold(it, "%", Confidence.YOURS) },
            // The allowance is part of the rule, so it is part of the rendered test: a table that
            // says only "14.0% or under" beside "a hard gate cannot be broken" is what made a
            // model refuse a bottle the digest had just marked conditional.
            test = if (alcoholCeiling != null) {
                "${fmt(alcoholCeiling)}% or under; up to ${fmt(ABV_CEILING)}% only with a cool " +
                    "site or food; over ${fmt(ABV_CEILING)}% is out"
            } else {
                "No ceiling typed"
            },
            source = if (alcoholCeiling != null) "typed on the Taste screen" else "not answered",
            confidence = if (alcoholCeiling != null) Confidence.YOURS else Confidence.UNKNOWN
        ),
        GateSpec(
            id = GateId.G2_PLACE,
            severity = Severity.SOFT,
            threshold = null,
            test = "Cool, specific appellation or a named vineyard",
            source = "your earlier notes, the wording ours",
            confidence = Confidence.OURS
        ),
        GateSpec(
            id = GateId.G3_DRY,
            severity = Severity.SOFT,
            threshold = sugarCeiling?.let { Threshold(it, "g/L", Confidence.OURS) },
            test = if (sugarCeiling != null) {
                "Dry — under ${fmt(sugarCeiling)} g/L"
            } else {
                "No sweetness answer"
            },
            // "None, please" is Yours; the 4.0 g/L threshold is our number, and it prints as Ours.
            source = if (sugarCeiling != null) {
                listOfNotNull(sugarSource, "the threshold ours").joinToString(", ")
            } else {
                "not answered"
            },
            confidence = if (sugarCeiling != null) Confidence.OURS else Confidence.UNKNOWN
        ),
        GateSpec(
            id = GateId.G4_STYLE,
            severity = Severity.SOFT,
            threshold = null,
            test = "Herbal, peppery, savory, bright, cool-site or neutral oak — not jammy, " +
                "plush, baked, sweet oak, fruit bomb or easy drinking",
            source = "your earlier notes, the wording ours",
            confidence = Confidence.OURS
        )
    )

    /** Every gate, in authored order. */
    fun evaluate(
        row: GateRow,
        dish: Dish?,
        specs: List<GateSpec>,
        scope: GateScope = GateScope.PURCHASE
    ): List<GateResult> {
        val results = specs.map { spec ->
            when (spec.id) {
                GateId.G1_ALCOHOL -> alcohol(row, dish, spec)
                GateId.G2_PLACE -> place(row, spec)
                GateId.G3_DRY -> dry(row, dish, spec)
                GateId.G4_STYLE -> style(row, spec)
            }
        }
        if (scope != GateScope.OWNED) return results
        // The hard gate is forgiven only when it is the only thing wrong: "I'd drink it anyway" is
        // about a bottle that otherwise fits, not about overriding the rest of the profile too.
        val hard = specs.filter { it.severity == Severity.HARD }.map { it.title }.toSet()
        if (results.any { it.verdict == GateVerdict.FAIL && it.gate !in hard }) return results
        return results.map { result ->
            if (result.verdict == GateVerdict.FAIL && result.gate in hard) {
                result.copy(
                    verdict = GateVerdict.CONDITIONAL,
                    detail = "${result.detail} — you already own this bottle, so drink it; it is " +
                        "not one to buy again"
                )
            } else {
                result
            }
        }
    }

    /**
     * FAIL removes a candidate. UNKNOWN keeps it out of the ranked picks but reports it, so an
     * unknown-ABV bottle loses to one whose number is on record instead of being quietly promoted.
     */
    fun isOrderable(verdicts: List<GateResult>): Boolean =
        verdicts.none { it.verdict == GateVerdict.FAIL || it.verdict == GateVerdict.UNKNOWN }

    private fun alcohol(row: GateRow, dish: Dish?, spec: GateSpec): GateResult {
        val ceiling = spec.threshold?.value
            ?: return GateResult(spec.title, GateVerdict.UNKNOWN, "No alcohol ceiling was typed", spec.configured)
        // Compare on the printed one-decimal value, never on the raw float.
        val abv = row.abv?.let { round1(it) }
        if (abv == null) {
            val typical = row.abvTypical
                ?: return GateResult(
                    spec.title, GateVerdict.UNKNOWN, "ABV unknown — check the label", spec.configured
                )
            return typicalAlcohol(typical, ceiling, spec)
        }
        val printed = fmt(abv)
        return when {
            abv <= ceiling -> GateResult(
                spec.title, GateVerdict.PASS, "$printed% — inside your ${fmt(ceiling)}% ceiling", spec.configured
            )
            abv > ABV_CEILING -> GateResult(
                spec.title,
                GateVerdict.FAIL,
                "$printed% is over the 14.5 ceiling, above your ${fmt(ceiling)}%",
                spec.configured
            )
            row.hasCoolSite -> GateResult(
                spec.title,
                GateVerdict.CONDITIONAL,
                "$printed% — above your ${fmt(ceiling)}%, cool site",
                spec.configured
            )
            dish != null -> GateResult(
                spec.title,
                GateVerdict.CONDITIONAL,
                "$printed% — above your ${fmt(ceiling)}%, with ${dish.label}",
                spec.configured
            )
            // No dish on the record names nothing: the generic "allowed for the food" is
            // forbidden here, so a bottle with no evidence says what would clear it instead.
            // A conditional that prints its missing basis, never a silent pass.
            else -> GateResult(
                spec.title,
                GateVerdict.CONDITIONAL,
                "$printed% — at your ceiling; needs a dish or a cool site",
                spec.configured
            )
        }
    }

    /**
     * The alcohol gate answered from what this kind of wine usually carries.
     *
     * The label prints no ABV, so the alternative to this was "ABV unknown — check the label" on
     * every bottle in the shop. The range is the honest form of the answer: a Napa red is 13.8–14.5%
     * and a Mosel Riesling is 11.0–12.5%, and the line says "usually" so nobody reads it as the
     * bottle's own number. A range that sits entirely under the ceiling passes; one entirely over
     * 14.5% fails; anything straddling is conditional and names the side that is uncertain.
     */
    private fun typicalAlcohol(
        typical: ClosedFloatingPointRange<Double>,
        ceiling: Double,
        spec: GateSpec
    ): GateResult {
        val low = fmt(round1(typical.start))
        val high = fmt(round1(typical.endInclusive))
        return when {
            typical.endInclusive <= ceiling -> GateResult(
                spec.title,
                GateVerdict.PASS,
                "usually $low–$high% — under your ${fmt(ceiling)}% ceiling",
                spec.configured
            )
            typical.start > ABV_CEILING -> GateResult(
                spec.title,
                GateVerdict.FAIL,
                "usually $low–$high% — over the ${fmt(ABV_CEILING)} ceiling, above your " +
                    "${fmt(ceiling)}%",
                spec.configured
            )
            typical.start > ceiling -> GateResult(
                spec.title,
                GateVerdict.CONDITIONAL,
                "usually $low–$high% — over your ${fmt(ceiling)}% unless the label says otherwise",
                spec.configured
            )
            else -> GateResult(
                spec.title,
                GateVerdict.CONDITIONAL,
                "usually $low–$high% — under your ${fmt(ceiling)}% at the low end; the label settles it",
                spec.configured
            )
        }
    }

    private fun place(row: GateRow, spec: GateSpec): GateResult {
        if (!row.vineyard.isNullOrBlank()) {
            return GateResult(spec.title, GateVerdict.PASS, "${row.vineyard} is a named vineyard", spec.configured)
        }
        val raw = row.appellation?.trim()?.takeIf { it.isNotBlank() }
            ?: return GateResult(
                spec.title, GateVerdict.UNKNOWN, "No place on the record — check the label", spec.configured
            )
        val appellation = raw.lowercase()
        if (appellation in SPECIFIC_PLACE) {
            return GateResult(
                spec.title, GateVerdict.PASS, "$raw — a specific place", spec.configured
            )
        }
        // The authored fail needs every half: a big appellation, an invented brand, no
        // vineyard, above $10. A real brand on the record — even a second label — withholds
        // the invented-brand half, so the bottle reads unknown instead of failed.
        val invented = row.producer.isNullOrBlank()
        val price = row.priceUsd
        return if (price != null && price > 10.0 && invented) {
            GateResult(
                spec.title,
                GateVerdict.FAIL,
                "$raw is a broad appellation, invented brand, no vineyard named, and it is over \$10",
                spec.configured
            )
        } else {
            GateResult(
                spec.title, GateVerdict.UNKNOWN, "$raw — broad appellation, no vineyard named",
                spec.configured
            )
        }
    }

    private fun dry(row: GateRow, dish: Dish?, spec: GateSpec): GateResult {
        val ceiling = spec.threshold?.value
            ?: return GateResult(spec.title, GateVerdict.UNKNOWN, "No sweetness answer", spec.configured)
        val sugar = row.sugarGL?.let { round1(it) }
        if (sugar == null) {
            // Sugar is on no front label ever made, so the table-wine answer is the answer: a
            // still wine under the user's g/L ceiling is dry, and the line says how it knows.
            val typical = row.sugarTypical
                ?: return GateResult(
                    spec.title, GateVerdict.UNKNOWN, "Residual sugar is not on the label",
                    spec.configured
                )
            return if (typical <= ceiling) {
                GateResult(
                    spec.title,
                    GateVerdict.PASS,
                    "dry table wine — about ${fmt(round1(typical))} g/L, under your " +
                        "${fmt(ceiling)} g/L",
                    spec.configured
                )
            } else {
                GateResult(
                    spec.title,
                    GateVerdict.FAIL,
                    "about ${fmt(round1(typical))} g/L — over your ${fmt(ceiling)} g/L",
                    spec.configured
                )
            }
        }
        val printed = fmt(sugar)
        return when {
            sugar <= ceiling -> GateResult(
                spec.title, GateVerdict.PASS, "$printed g/L — dry, under your ${fmt(ceiling)} g/L", spec.configured
            )
            // The off-dry Riesling the chicken-tikka example recommends: a pass that has to say why.
            dish?.spicy == true -> GateResult(
                spec.title,
                GateVerdict.CONDITIONAL,
                "$printed g/L — above your ${fmt(ceiling)} g/L, allowed with the spice",
                spec.configured
            )
            else -> GateResult(
                spec.title,
                GateVerdict.FAIL,
                "$printed g/L — over your ${fmt(ceiling)} g/L with nothing spicy to carry it",
                spec.configured
            )
        }
    }

    private fun style(row: GateRow, spec: GateSpec): GateResult {
        val text = row.description.lowercase()
        if (STYLE_FAIL.any { it in text }) {
            val word = STYLE_FAIL.first { it in text }
            return GateResult(spec.title, GateVerdict.FAIL, "\"$word\" is on the avoid list", spec.configured)
        }
        if (STYLE_PASS.any { it in text }) {
            val word = STYLE_PASS.first { it in text }
            return GateResult(spec.title, GateVerdict.PASS, "\"$word\" is the kind of word wanted", spec.configured)
        }
        return GateResult(
            spec.title, GateVerdict.UNKNOWN,
            "Style: no herbal, peppery or savoury signal on the label", spec.configured
        )
    }

    private fun round1(value: Double): Double = Math.round(value * 10.0) / 10.0

    fun fmt(value: Double): String = String.format(Locale.US, "%.1f", value)
}
