package com.wineverdict.app.data

import com.wineverdict.app.model.Wine

/**
 * The one thing worth doing next about a scanned bottle, derived from the gates that did not pass.
 *
 * The card used to print the model's own `next_tip`, which promised a photograph of the back label
 * "so it would reveal the volume and barcode". Neither volume nor barcode is an input to any of the
 * four gates, and net contents is in practice a front-label item, so the box sent the user to take a
 * photo for nothing. A next step is named here only when it is a fact a gate actually turns on: the
 * price the place gate's over-$10 half reads, the dish that clears 14.0–14.5%, or the ABV when the
 * label printed none. When no such fact is missing, it says so instead of asking for a photo.
 */
object ScanNextStep {

    fun line(wine: Wine, rules: PalateRules): String {
        val row = GateRow.of(wine)
        val gates = rules.verdicts(wine, dish = null)
        fun verdict(id: GateId): GateVerdict =
            gates.firstOrNull { it.gate == id.title }?.verdict ?: GateVerdict.PASS

        val moves = mutableListOf<String>()

        // G1 turns on the ABV (usually printed on the back) and, between the typed ceiling and
        // 14.5%, on food being on the table. Above 14.5% nothing clears it, so nothing is asked.
        val ceiling = rules.maxAlcohol
        if (ceiling != null && verdict(GateId.G1_ALCOHOL) != GateVerdict.PASS) {
            if (row.abv == null) {
                moves += "the ABV, which the back label usually prints"
            } else if (row.abv > ceiling && row.abv <= GateRegistry.ABV_CEILING && !row.hasCoolSite) {
                moves += "a dish, if you are eating — that is what clears ${GateRegistry.fmt(row.abv)}%"
            }
        }

        // G2 either cannot read a place at all, or is waiting on the price its over-$10 half uses.
        if (verdict(GateId.G2_PLACE) != GateVerdict.PASS) {
            if (row.appellation.isNullOrBlank()) {
                moves += "the place, if the label prints an appellation or a vineyard"
            } else {
                moves += "the price on the tag — it is the over-\$10 half of the place gate"
            }
        }

        // G3 and G4 are deliberately absent: sugar is not on a label, and tasting words are not on
        // the front of one, so another photo would change neither answer.
        if (moves.isEmpty()) {
            return "Nothing further on the label would move a gate — the rest needs your own note " +
                "on the bottle."
        }
        return "Next: " + moves.joinToString(", or ") + "."
    }
}
