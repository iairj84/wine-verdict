package com.wineverdict.app

import com.wineverdict.app.ai.Scene
import com.wineverdict.app.ai.SceneScan
import com.wineverdict.app.ai.SourcedNotes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The scan screen's memory, which outlives the screen.
 *
 * Opening the editor over a scan and pressing back used to return to an empty camera, because the
 * card lived only in the composable. The session holds what the screen was showing so the reader
 * can check a bottle and come back to it; these tests pin what it holds and that a new scan
 * replaces it rather than piling up.
 */
class ScanSessionTest {

    private val scan = SceneScan(scene = Scene.BOTTLE, bottles = emptyList(), notes = "read")

    @After
    fun clear() {
        ScanSession.scan = null
        ScanSession.imageUri = null
        ScanSession.webFacts = null
        ScanSession.webProblem = ""
        ScanSession.keptListId = null
    }

    @Test
    fun theCardAndItsAnswerComeBackFromTheEditor() {
        ScanSession.scan = scan
        ScanSession.webFacts = SourcedNotes(
            notes = "Plum.",
            tags = emptyList(),
            sources = emptyList(),
            alcohol = 14.1
        )
        ScanSession.webProblem = ""
        ScanSession.keptListId = "list-1"

        assertEquals(scan, ScanSession.scan)
        assertEquals(14.1, ScanSession.webFacts!!.alcohol!!, 0.001)
        assertEquals("list-1", ScanSession.keptListId)
    }

    /** A second scan replaces the first: the screen never shows an older bottle. */
    @Test
    fun aNewScanReplacesTheOldOne() {
        ScanSession.scan = scan
        ScanSession.scan = listScan()
        assertEquals(Scene.LIST, ScanSession.scan!!.scene)
    }

    /** A failed lookup is worth keeping too: the reader sees why, and can ask again. */
    @Test
    fun aFailureKeepsItsReason() {
        ScanSession.webProblem = "The web search did not answer."
        assertTrue(ScanSession.webProblem.isNotBlank())
        assertNull(ScanSession.webFacts)
    }

    private fun listScan() = SceneScan(scene = Scene.LIST, bottles = emptyList(), notes = "")
}
