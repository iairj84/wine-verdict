package com.wineverdict.app.data

import com.wineverdict.app.model.Wine

/**
 * The one thing worth doing next about a scanned bottle, derived from the gates that did not pass.
 *
 * The card used to print the model's own `next_tip`, which promised a photograph of the back label
 * "so it would reveal the volume and barcode". Neither volume nor barcode is an input to any of the
 * four gates, and net contents is in practice a front-label item, so the box sent the user to take a
 * photo for nothing. Each non-pass gate is asked what would actually move it from its current
 * state, and only that is named: a price cannot move the place gate — its fail needs all four
 * halves, so a real second label stays unknown whether the tag says $18 or $80 — and price is
 * only relevant when the app is deciding whether to order something, which is the Cellar path,
 * not this box. In practice that leaves the ABV off the back label when the record has none, the place when the
 * record has none, and the dish between the typed ceiling and 14.5%. When no missing fact could
 * move a gate, it says so instead of asking for a photo.
 */
object ScanNextStep {

    fun line(wine: Wine, rules: PalateRules, typical: TypicalBottle? = null): String {
        val row = GateRow.of(wine, typical)
        val gates = rules.verdicts(wine, dish = null, typical = typical)
        fun verdict(id: GateId): GateVerdict =
            gates.firstOrNull { it.gate == id.title }?.verdict ?: GateVerdict.PASS

        val moves = mutableListOf<String>()

        // G1 with no ABV on the record is moved by the ABV itself; between the typed ceiling and
        // 14.5% with no cool site, it is moved by food on the table. Above 14.5% nothing clears
        // it, with a cool site it already has its basis, and with no typed ceiling no photo
        // types one — so none of those ask for anything.
        val ceiling = rules.maxAlcohol
        if (ceiling != null && verdict(GateId.G1_ALCOHOL) != GateVerdict.PASS) {
            if (row.abv == null) {
                moves += "the ABV off the back label"
            } else if (row.abv > ceiling && row.abv <= GateRegistry.ABV_CEILING && !row.hasCoolSite) {
                moves += "a dish, if you are eating"
            }
        }

        // G2 with no place on the record is moved by the place itself. A broad appellation
        // already on the record is not moved by a price: the fail needs all four halves, so a
        // real brand stays unknown at $18 and at $80.
        if (verdict(GateId.G2_PLACE) != GateVerdict.PASS && row.appellation.isNullOrBlank()) {
            moves += "the place if the label names one"
        }

        // G3 and G4 are deliberately absent: sugar is not on a label, and tasting words are not on
        // the front of one, so another photo would change neither answer.
        if (moves.isEmpty()) {
            return "Nothing further on the label would move a gate."
        }
        return "Next: " + moves.joinToString(" or ") + "."
    }
}
