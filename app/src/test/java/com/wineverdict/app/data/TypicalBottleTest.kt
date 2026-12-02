package com.wineverdict.app.data

import com.wineverdict.app.ai.SourcedNotes
import com.wineverdict.app.model.Wine
import com.wineverdict.app.model.WineType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The typicals a shop card falls back on when a front label prints no numbers.
 *
 * The rule under test is the one the card now keeps: the lookup runs first and a page's figure
 * always wins, but where nothing was found the card speaks in ranges and says "usually" rather
 * than printing "ABV unknown" and grading the label's blanks.
 */
class TypicalBottleTest {

    private fun bottle(
        producer: String = "Artesa",
        name: String = "Tempranillo",
        type: WineType = WineType.RED,
        region: String = "California",
        appellation: String = "Napa Valley",
        grapes: List<String> = listOf("Tempranillo"),
        notes: String = ""
    ) = Wine(
        producer = producer,
        name = name,
        vintage = 2020,
        type = type,
        region = region,
        appellation = appellation,
        grapes = grapes,
        expertNotes = notes
    )

    private fun alcoholLine(wine: Wine, ceiling: Double = 14.0): GateResult =
        PalateRules(maxAlcohol = ceiling).verdicts(wine, typical = TypicalBottle.of(wine))
            .first { it.gate == GateId.G1_ALCOHOL.title }

    private fun dryLine(wine: Wine, sugar: Double = 4.0): GateResult =
        PalateRules(maxSugar = sugar).verdicts(wine, typical = TypicalBottle.of(wine))
            .first { it.gate == GateId.G3_DRY.title }

    @Test
    fun aNapaRedIsTheBandNapaRedsAre() {
        assertEquals(13.8..14.5, TypicalBottle.of(bottle()).abv)
    }

    @Test
    fun aCoolerPlaceIsReadBeforeTheCountry() {
        // Pinot Noir in Oregon is not a Napa cabernet, and the band list is ordered for exactly that.
        val pinot = bottle(
            producer = "Stoller", name = "Pinot Noir", region = "Oregon",
            appellation = "Dundee Hills", grapes = listOf("Pinot Noir")
        )
        assertEquals(12.8..13.8, TypicalBottle.of(pinot).abv)
    }

    @Test
    fun aMoselRieslingIsUnderTwelveAndAHalf() {
        val riesling = bottle(
            producer = "Dr. Loosen", name = "Riesling", type = WineType.WHITE,
            region = "Mosel", appellation = "Mosel", grapes = listOf("Riesling")
        )
        assertEquals(11.0..12.5, TypicalBottle.of(riesling).abv)
    }

    @Test
    fun aStillTableWineIsDryAndAPortIsNot() {
        assertEquals(2.5, TypicalBottle.of(bottle()).sugarGL!!, 0.001)
        assertNull(TypicalBottle.of(bottle(type = WineType.FORTIFIED)).sugarGL)
        assertNull(TypicalBottle.of(bottle(type = WineType.DESSERT)).sugarGL)
    }

    @Test
    fun aNoteThatSaysOffDryIsNotCalledDry() {
        val offDry = bottle(type = WineType.WHITE, grapes = listOf("Riesling"), notes = "off-dry")
        assertNull(TypicalBottle.of(offDry).sugarGL)
    }

    @Test
    fun aRangeUnderTheCeilingPassesAndSaysUsually() {
        val line = alcoholLine(bottle(appellation = "Bordeaux", region = "Bordeaux"))
        assertEquals(GateVerdict.PASS, line.verdict)
        assertTrue(line.detail, line.detail.contains("usually"))
        assertTrue(line.detail, line.detail.contains("under your 14.0% ceiling"))
    }

    @Test
    fun aRangeStraddlingTheCeilingIsConditionalNotSilent() {
        val line = alcoholLine(bottle())
        assertEquals(GateVerdict.CONDITIONAL, line.verdict)
        assertTrue(line.detail, line.detail.contains("usually 13.8–14.5%"))
        assertTrue(line.detail, line.detail.contains("the label settles it"))
    }

    @Test
    fun aRangeEntirelyOverTheCeilingFails() {
        val port = bottle(
            name = "Vintage Port", type = WineType.FORTIFIED, region = "Douro",
            appellation = "Douro", grapes = listOf("Touriga Nacional")
        )
        val line = alcoholLine(port)
        assertEquals(GateVerdict.FAIL, line.verdict)
        assertTrue(line.detail, line.detail.contains("usually 18.0–20.5%"))
    }

    @Test
    fun aRangeStartingAboveTheCeilingIsConditionalNotAPass() {
        val zin = bottle(name = "Zinfandel", region = "Sonoma", appellation = "Dry Creek Valley")
        // No band word for Dry Creek, so the Sonoma band applies; the point here is the wording
        // when the whole range sits at or over the typed ceiling.
        val line = alcoholLine(zin, ceiling = 13.0)
        assertEquals(GateVerdict.CONDITIONAL, line.verdict)
        assertTrue(line.detail, line.detail.contains("unless the label says otherwise"))
    }

    @Test
    fun sugarIsAnsweredByTheTableWineItIs() {
        val line = dryLine(bottle())
        assertEquals(GateVerdict.PASS, line.verdict)
        assertTrue(line.detail, line.detail.contains("dry table wine"))
        assertTrue(line.detail, line.detail.contains("2.5 g/L"))
    }

    @Test
    fun aCellarRecordWithNoTypicalsKeepsTheOldAnswer() {
        // Nothing changes for the cellar page: without a typical the gate still says what it does
        // not know, which is what "the record has no ABV" honestly means there.
        val line = PalateRules(maxAlcohol = 14.0).verdicts(bottle())
            .first { it.gate == GateId.G1_ALCOHOL.title }
        assertEquals(GateVerdict.UNKNOWN, line.verdict)
        assertTrue(line.detail, line.detail.contains("ABV unknown"))
    }

    // ---- the place a lookup names, when the label only names the county ------------------------

    private fun found(appellation: String, region: String) = SourcedNotes(
        notes = "", tags = emptyList(), sources = emptyList(),
        appellation = appellation, region = region
    )

    @Test
    fun theLookupsNarrowerPlaceBeatsTheLabelsBroadOne() {
        val wine = bottle(appellation = "Napa Valley")
        val filled = wine.withDetails(found("Carneros", "Napa Valley"), null, 1L)
        assertEquals("Carneros", filled.appellation)
        assertEquals(
            GateVerdict.PASS,
            PalateRules().verdicts(filled).first { it.gate == GateId.G2_PLACE.title }.verdict
        )
    }

    @Test
    fun aLookupsBroaderPlaceNeverReplacesTheLabelsNarrowOne() {
        val wine = bottle(appellation = "Carneros")
        val filled = wine.withDetails(found("Napa Valley", "California"), null, 1L)
        assertEquals("Carneros", filled.appellation)
    }

    @Test
    fun theNoteNamesTheVineyardTheLabelOnlyCountied() {
        // The Artesa card: NAPA VALLEY on the glass, and the note saying Carneros. The place gate
        // is about specificity, so it reads the narrower place the prose actually names.
        val wine = bottle(appellation = "Napa Valley").copy(
            expertNotes = "Artesa, in the Carneros region of Napa Valley, works with Spanish " +
                "varieties on cool sites."
        )
        val place = PalateRules().verdicts(wine).first { it.gate == GateId.G2_PLACE.title }
        assertEquals(GateVerdict.PASS, place.verdict)
        assertTrue(place.detail, place.detail.contains("Carneros"))
    }

    @Test
    fun aPlaceTheLabelOmittedIsFilled() {
        val wine = bottle(appellation = "")
        val filled = wine.withDetails(found("Carneros", "Napa Valley"), null, 1L)
        assertEquals("Carneros", filled.appellation)
        assertFalse(filled.appellation.isBlank())
    }
}
