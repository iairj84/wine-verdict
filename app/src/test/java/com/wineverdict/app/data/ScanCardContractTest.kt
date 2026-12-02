package com.wineverdict.app.data

import com.wineverdict.app.ai.ScanParsing
import com.wineverdict.app.ai.withFinePrint
import com.wineverdict.app.model.Wine
import com.wineverdict.app.model.WineType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-11-30 (D1–D3): the scan-card output contract.
 *
 * No card grants a permission whose evidence is absent, no card prints a year that is not
 * in a sourced field, and the card shows the most specific place it has with every non-pass
 * gate reaching it as a line. All offline.
 */
class ScanCardContractTest {

    private val rules = PalateRules(maxAlcohol = 14.0)

    private fun profileWith(context: String?) = PalateProfile(
        answers = buildMap {
            put(QuickStart.Q_BUDGET, listOf(QuickStart.BUDGET_20_35))
            if (context != null) put(QuickStart.Q_CONTEXT, listOf(context))
        }
    )

    private fun innisfree() = Wine(
        producer = "Innisfree",
        name = "Cabernet Sauvignon",
        vintage = 2023,
        type = WineType.RED,
        country = "United States",
        region = "California",
        appellation = "",
        grapes = listOf("Cabernet Sauvignon"),
        alcohol = 14.5,
        drinkFrom = null,
        drinkTo = null,
        drinkSource = null
    )

    private fun alcoholVerdicts(abv: Double?, dish: Dish? = null, ceiling: Double = 14.0) =
        GateRegistry.evaluate(GateRow(abv = abv), dish, GateRegistry.specs(alcoholCeiling = ceiling))
            .first { it.gate == GateId.G1_ALCOHOL.title }

    // 1. The scan path calls the alcohol gate with no dish: dish=null never prints a permission.
    @Test
    fun scanPathAlcoholWithNullDishNeverGrantsAPermission() {
        listOf(13.9, 14.2, 14.5).forEach { abv ->
            val v = alcoholVerdicts(abv, null)
            assertFalse(v.detail, v.detail.contains("allowed for"))
            assertFalse(v.detail, v.detail.contains("the food"))
        }
    }

    // 2. Every standing context answer still leaves the card without "allowed for" / "the food".
    @Test
    fun everyContextAnswerLeavesTheCardWithoutAFoodPermission() {
        val contexts = listOf(
            QuickStart.CTX_WEEKNIGHT, QuickStart.CTX_WEEKEND,
            QuickStart.CTX_TAKEOUT, QuickStart.CTX_RESTAURANT
        )
        contexts.forEach { ctx ->
            val advice = BuyAdvice.forBottle(
                wine = innisfree(),
                rules = rules,
                profile = profileWith(ctx),
                cellar = emptyList(),
                occasion = BuyAdvice.Occasion.SHOP,
                dish = null
            )
            val text = (advice.reasons + advice.unknowns).joinToString("\n")
            assertFalse("context $ctx", text.contains("allowed for"))
            assertFalse("context $ctx", text.contains("the food"))
        }
    }

    // 3. A conditional names its dish.
    @Test
    fun conditionalNamesTheDish() {
        val v = alcoholVerdicts(14.2, Dish("roast turkey"))
        assertEquals(GateVerdict.CONDITIONAL, v.verdict)
        assertTrue(v.detail, v.detail.contains("turkey"))
    }

    // 4. Null dish never prints "the food", from under the ceiling to over it.
    @Test
    fun nullDishNeverPrintsTheFood() {
        listOf(13.5, 13.9, 14.0, 14.2, 14.5, 14.6, 15.0).forEach { abv ->
            val v = alcoholVerdicts(abv, null)
            assertFalse("abv $abv: ${v.detail}", v.detail.contains("the food"))
            if (abv <= 14.5) {
                assertFalse("abv $abv: ${v.detail}", v.detail.contains("allowed for"))
            }
        }
    }

    // 5. Rounding happens before the ceiling check: 14.56 reads as 14.6 and fails.
    @Test
    fun fourteenFiftySixReadsAsFourteenSixAndFails() {
        val v = alcoholVerdicts(14.56, null)
        assertEquals(GateVerdict.FAIL, v.verdict)
        assertTrue(v.detail, v.detail.contains("14.6"))
    }

    // 6. Model drink_from/drink_to are discarded, with no source written.
    @Test
    fun modelDrinkWindowIsDiscarded() {
        val raw = """{"producer":"Innisfree","name":"Cabernet Sauvignon","vintage":2023,
            |"type":"red","country":"United States","region":"California","appellation":"",
            |"alcohol":14.5,"drink_from":2026,"drink_to":2030,"label_text":"NAPA VALLEY"}""".trimMargin()
        val parsed = ScanParsing.parseLabel(raw, "USD")
        assertNull(parsed.wine.drinkFrom)
        assertNull(parsed.wine.drinkTo)
        assertNull(parsed.wine.drinkSource)
    }

    // 7. Unsourced years stay off the card: no window row, no "drinkable now".
    @Test
    fun unsourcedWindowStaysOffTheCard() {
        val wine = innisfree().copy(drinkFrom = 2026, drinkTo = 2030, drinkSource = null)
        assertFalse(wine.hasSourcedWindow)
        val advice = BuyAdvice.forBottle(
            wine = wine, rules = rules, profile = profileWith(null),
            cellar = emptyList(), occasion = BuyAdvice.Occasion.SHOP, dish = null
        )
        val text = (advice.reasons + advice.unknowns).joinToString("\n")
        assertFalse(text, text.contains("2026"))
        assertFalse(text, text.contains("drinkable now"))
        assertTrue(BuyAdvice.chips(wine, rules, emptyList()).none { it.text.contains("2026") })
    }

    // 8. The subtitle prints the most specific place it has.
    @Test
    fun subtitlePrefersAppellationOverRegion() {
        val wine = innisfree().copy(appellation = "Napa Valley", region = "California")
        assertTrue(wine.subtitle, wine.subtitle.contains("Napa Valley"))
        assertFalse(wine.subtitle, wine.subtitle.contains("California"))
        assertTrue(wine.subtitle, wine.subtitle.startsWith("Red · Napa Valley"))
    }

    // 9. OCR fills a blank appellation from the label text.
    @Test
    fun blankAppellationIsFilledFromOcr() {
        val filled = ScanParsing.appellationFromLabel("INNISFREE\nCABERNET SAUVIGNON\nNAPA VALLEY\n2023")
        assertEquals("Napa Valley", filled)
        val wine = innisfree().copy(appellation = filled, region = "California")
        assertFalse(wine.subtitle, wine.subtitle.contains("California"))
    }

    // 10. Innisfree: G2 UNKNOWN printed with place and vineyard words; badge may stand.
    @Test
    fun innisfreeCarriesAnUnknownPlaceLineAndMayStayWorthALook() {
        val wine = innisfree().copy(appellation = "Napa Valley")
        val gates = rules.verdicts(wine, dish = null)
        val place = gates.first { it.gate == GateId.G2_PLACE.title }
        assertEquals(GateVerdict.UNKNOWN, place.verdict)
        assertTrue(place.detail, place.detail.contains("Napa Valley"))
        assertTrue(place.detail, place.detail.contains("no vineyard"))
        val advice = BuyAdvice.forBottle(
            wine = wine, rules = rules, profile = profileWith(QuickStart.CTX_WEEKNIGHT),
            cellar = emptyList(), occasion = BuyAdvice.Occasion.SHOP, dish = null
        )
        assertEquals(BuyAdvice.Verdict.LOOK, advice.verdict)
        assertEquals("Worth a look", advice.verdict.label(false))
        val text = (advice.reasons + advice.unknowns).joinToString("\n")
        assertTrue(text, text.contains("Napa Valley"))
        assertTrue(text, text.contains("no vineyard"))
        assertTrue(text, text.contains("needs a dish or a cool site"))
    }

    // 11. Any FAIL gate suppresses the "Worth a look" badge.
    @Test
    fun anyFailSuppressesWorthALook() {
        val over = innisfree().copy(alcohol = 14.9, appellation = "Napa Valley")
        val advice = BuyAdvice.forBottle(
            wine = over, rules = rules, profile = profileWith(null),
            cellar = emptyList(), occasion = BuyAdvice.Occasion.SHOP, dish = null
        )
        assertEquals(BuyAdvice.Verdict.LEAVE, advice.verdict)
        assertFalse(advice.verdict.label(false).contains("Worth a look"))
    }

    // 12. The authored place fail needs every half; a real brand withholds it.
    @Test
    fun placeFailNeedsAnInventedBrand() {
        val specs = GateRegistry.specs()
        fun place(appellation: String, producer: String?, price: Double?) =
            GateRegistry.evaluate(
                GateRow(appellation = appellation, producer = producer, priceUsd = price),
                null, specs
            ).first { it.gate == GateId.G2_PLACE.title }.verdict
        assertEquals(GateVerdict.FAIL, place("Napa Valley", null, 25.0))
        assertEquals(
            "a real producer name withholds the invented-brand half",
            GateVerdict.UNKNOWN, place("Napa Valley", "Prospice", 25.0)
        )
    }

    // ---- 2026-11-30 (D1–D4): the polish pass on the same card --------------------------------

    private fun innisfreeScan() = ScanParsing.parseLabel(
        """{"wine_found":true,"producer":"Innisfree","name":"Cabernet Sauvignon","vintage":2023,
           |"type":"red","country":"United States","region":"California","appellation":"",
           |"grapes":["Cabernet Sauvignon"],"alcohol":14.5,"price_estimate":25,
           |"expert_notes":"A classic Napa Cabernet, though at 14.5% it sits slightly above your preferred alcohol threshold.",
           |"fit_reason":"At 14.5% this is slightly above the 14.0% you set.",
           |"label_text":"INNISFREE\nCabernet Sauvignon\nNAPA VALLEY\n2023\nALC. 14.5% BY VOL",
           |"next_tip":"A photo of the back label would reveal the volume and barcode.",
           |"uncertain_fields":["appellation"]}""".trimMargin(),
        "USD"
    )

    // 13. The next step names only what would move a gate from its current state: for Innisfree
    // the dish, and nothing else. A price cannot move the place gate — its fail needs all four
    // halves, so a real second label stays unknown at $18 and at $80.
    @Test
    fun theToBeSureBoxAsksOnlyForWhatMovesAGate() {
        val wine = innisfreeScan().wine.copy(appellation = "Napa Valley")
        val next = ScanNextStep.line(wine, rules)
        assertFalse(next, next.contains("barcode"))
        assertFalse(next, next.contains("volume"))
        assertFalse("the model's own tip must not be repeated", next.contains("back label"))
        assertFalse("price has no payoff on this box", next.contains("price"))
        assertTrue(next, next.contains("dish"))
    }

    // 13b. With no ABV on the record, the next step names the back label: a front label never
    // prints one, so "if the label prints it" sent the user back to a photo that cannot answer.
    @Test
    fun anUnknownAbvNamesTheBackLabel() {
        val wine = innisfree().copy(alcohol = null, appellation = "Napa Valley")
        val next = ScanNextStep.line(wine, rules)
        assertTrue(next, next.contains("back label"))
        assertFalse(next, next.contains("if the label prints it"))
    }

    // 13c. A figure the lookup filled is not asked for again: the ABV line above the box already
    // says which sheet it came from, so the box has nothing to add for G1.
    @Test
    fun aLookedUpAbvIsNotAskedForAgain() {
        val wine = innisfree().copy(alcohol = 14.1, appellation = "Napa Valley")
        val next = ScanNextStep.line(wine, rules)
        assertFalse(next, next.contains("ABV"))
        assertFalse(next, next.contains("back label"))
        assertTrue(next, next.contains("dish"))
    }

    // 14. When no missing fact could move a gate, the box says so instead of asking for a photo.
    @Test
    fun aSettledBottleIsNotSentToTakeAPhoto() {
        val settled = Wine(
            producer = "Innisfree",
            name = "Single Vineyard Cabernet",
            vintage = 2023,
            type = WineType.RED,
            region = "California",
            appellation = "Napa Valley",
            alcohol = 13.9,
            price = 22.0,
            expertNotes = "bright, peppery"
        )
        val next = ScanNextStep.line(settled, rules)
        assertFalse(next, next.contains("photo"))
        assertTrue(next, next.contains("Nothing further"))
    }

    // 15. The label text prints once, in its line-per-line form, even when a second read joined it.
    @Test
    fun theLabelTextPrintsOnceWhenTheSecondReadJoinsIt() {
        val first = innisfreeScan()
        val joined = first.copy(
            labelText = "INNISFREE Cabernet Sauvignon NAPA VALLEY 2023 ALC. 14.5% BY VOL"
        )
        val lines = ScanParsing.labelLines(first.withFinePrint(joined).labelText)
        assertEquals(
            listOf("INNISFREE", "Cabernet Sauvignon", "NAPA VALLEY", "2023", "ALC. 14.5% BY VOL"),
            lines
        )
        val rendered = lines.joinToString("\n")
        assertFalse(rendered, rendered.contains("INNISFREE Cabernet Sauvignon NAPA VALLEY"))
    }

    // 16. The record keeps what the model said; the card strips the gate's number at render.
    // An emptied reason renders nothing — no blank paragraph, no stray bullet.
    @Test
    fun theModelProseCannotRecharacterizeTheGateNumber() {
        val scan = innisfreeScan()
        assertTrue("the record keeps the model's words", scan.wine.expertNotes.contains("14.5%"))
        assertTrue("the record keeps the model's words", scan.fitReason.contains("14.0%"))
        val notes = ScanParsing.proseWithoutGateNumbers(scan.wine.expertNotes)
        val reason = ScanParsing.proseWithoutGateNumbers(scan.fitReason)
        assertFalse(notes, notes.contains("14.5%"))
        assertFalse(notes + " " + reason, (notes + " " + reason).contains("slightly above"))
        assertFalse(reason, reason.contains("14.0%"))
        assertTrue(notes, notes.contains("classic"))
        assertTrue("an emptied reason renders nothing", reason.isBlank())
        val alcohol = rules.verdicts(scan.wine.copy(appellation = "Napa Valley"), dish = null)
            .first { it.gate == GateId.G1_ALCOHOL.title }
        assertTrue(alcohol.detail, alcohol.detail.contains("14.5%"))
    }

    // 17. The gates that speak are the ones about the wine, in authored order. Sugar and a tasting
    // word are on no front label ever printed, so their absence is not a line on the card: 1.2.79
    // stopped grading the label's blanks.
    @Test
    fun theGatesThatSpeakAreTheOnesAboutTheWine() {
        val dryRules = PalateRules(maxAlcohol = 14.0, maxSugar = 4.0)
        val wine = innisfree().copy(appellation = "Napa Valley", price = 25.0)
        val advice = BuyAdvice.forBottle(
            wine = wine, rules = dryRules, profile = PalateProfile(answers = emptyMap()),
            cellar = emptyList(), occasion = BuyAdvice.Occasion.SHOP, dish = null
        )
        val reasons = advice.reasons
        assertEquals(reasons.joinToString("\n"), 2, reasons.size)
        assertTrue(reasons[0], reasons[0].contains("at your ceiling"))
        assertTrue(reasons[1], reasons[1].contains("Napa Valley"))
        val all = (reasons + advice.unknowns).joinToString("\n")
        assertFalse(all, all.contains("Residual sugar"))
        assertFalse(all, all.contains("no herbal, peppery or savoury"))
    }

    // 17b. The same bottle with the typicals a shop card passes: no number on the label, and the
    // verdict is still spoken — "usually" for the ABV, "dry table wine" for the sugar — instead of
    // two unknowns and an unchecked ceiling.
    @Test
    fun aLabelWithNoNumbersIsStillJudged() {
        val dryRules = PalateRules(maxAlcohol = 14.0, maxSugar = 4.0)
        val wine = innisfree().copy(alcohol = null, appellation = "Napa Valley", price = 25.0)
        val advice = BuyAdvice.forBottle(
            wine = wine, rules = dryRules, profile = PalateProfile(answers = emptyMap()),
            cellar = emptyList(), occasion = BuyAdvice.Occasion.SHOP, dish = null,
            typical = TypicalBottle.of(wine)
        )
        val all = (advice.reasons + advice.unknowns).joinToString("\n")
        assertFalse(all, all.contains("ABV unknown"))
        assertFalse(all, all.contains("cannot be checked"))
        assertTrue(all, all.contains("usually 13.8–14.5%"))
        assertTrue(all, all.contains("dry table wine"))
    }

    // 18. A G4 pass names the authored token that matched, so the pass is checkable.
    @Test
    fun aG4PassNamesTheAuthoredTokenThatMatched() {
        val wine = innisfree().copy(appellation = "Napa Valley", expertNotes = "Bright and peppery")
        val style = rules.verdicts(wine, dish = null).first { it.gate == GateId.G4_STYLE.title }
        assertEquals(GateVerdict.PASS, style.verdict)
        assertTrue(style.detail, GateRegistry.STYLE_PASS.any { style.detail.contains("\"$it\"") })
    }
}
