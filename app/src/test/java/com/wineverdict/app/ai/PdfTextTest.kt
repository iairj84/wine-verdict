package com.wineverdict.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream

/**
 * The words inside a tech-sheet PDF.
 *
 * The 2020 Artesa card kept a refusal about the 2016 and 2017 sheets while the 2017 sheet's own
 * figure — *ALC: 14.1% by vol.* — sat inside its PDF, because the snippet carries the vineyard
 * paragraph and the lookup refused PDFs as page text. The figure reaches the deterministic reader
 * only if the sheet's own words are read, so these tests build small PDFs the way a winery's
 * generator writes them and check the words come back out.
 */
class PdfTextTest {

    private fun flate(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out).use { it.write(text.toByteArray(Charsets.ISO_8859_1)) }
        return out.toByteArray()
    }

    private fun pdf(vararg streams: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
        streams.forEachIndexed { index, (dict, data) ->
            out.write(
                "${index + 1} 0 obj\n<< /Length ${data.size} $dict >>\nstream\n"
                    .toByteArray(Charsets.ISO_8859_1)
            )
            out.write(data)
            out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        }
        return out.toByteArray()
    }

    @Test
    fun aFlateStreamShowsItsWords() {
        val content = "BT /F1 12 Tf 72 720 Td (2017 Artesa Tempranillo) Tj ET\n" +
            "BT (Technical Data ALC: 14.1% by vol.) Tj ET"
        val text = PdfText.extract(pdf("/Filter /FlateDecode" to flate(content)))
        assertTrue(text, text.contains("2017 Artesa Tempranillo"))
        assertTrue(text, text.contains("ALC: 14.1% by vol."))
    }

    @Test
    fun anUncompressedStreamReadsAsIs() {
        val content = "BT (2017 Tempranillo) Tj ET"
        val text = PdfText.extract(pdf("" to content.toByteArray(Charsets.ISO_8859_1)))
        assertTrue(text, text.contains("2017 Tempranillo"))
    }

    @Test
    fun kerningArraysJoinWithoutSpaces() {
        val content = "BT [(ALC:) 80 (14.1% by vol.)] TJ ET"
        val text = PdfText.extract(pdf("" to content.toByteArray(Charsets.ISO_8859_1)))
        assertTrue(text, text.contains("ALC:14.1% by vol."))
    }

    @Test
    fun escapedParenthesesSurvive() {
        val content = "BT (Aged 12 months in \\(new\\) French oak) Tj ET"
        val text = PdfText.extract(pdf("" to content.toByteArray(Charsets.ISO_8859_1)))
        assertTrue(text, text.contains("Aged 12 months in (new) French oak"))
    }

    @Test
    fun hexStringsDecode() {
        val content = "BT (Year: ) Tj <32303137> Tj ET"
        val text = PdfText.extract(pdf("" to content.toByteArray(Charsets.ISO_8859_1)))
        assertTrue(text, text.contains("2017"))
    }

    @Test
    fun aTruncatedStreamIsNotHalfAText() {
        val content = "BT (2017 Tempranillo ALC: 14.1% by vol.) Tj ET"
        val bytes = pdf("/Filter /FlateDecode" to flate(content))
        // No endstream: the cut is not valid zlib, so nothing is claimed.
        val cut = newString(bytes).substringBefore("endstream").toByteArray(Charsets.ISO_8859_1)
        assertEquals("", PdfText.extract(cut))
    }

    @Test
    fun anEncryptedPdfReadsAsNothing() {
        val bytes = "%PDF-1.4\n1 0 obj\n<< /Encrypt 5 0 R >>\nendobj\n"
            .toByteArray(Charsets.ISO_8859_1)
        assertEquals("", PdfText.extract(bytes))
    }

    @Test
    fun anImageOnlyStreamIsSkipped() {
        val text = PdfText.extract(pdf("/Filter /DCTDecode" to byteArrayOf(1, 2, 3, 4)))
        assertEquals("", text)
    }

    @Test
    fun notAPdfIsNothing() {
        assertEquals("", PdfText.extract("hello".toByteArray()))
        assertEquals("", PdfText.extract(ByteArray(0)))
    }

    @Test
    fun thePdfHeaderIsRecognised() {
        assertTrue(PdfText.looksLikePdf("%PDF-1.7\n%...".toByteArray()))
        assertFalse(PdfText.looksLikePdf("<html>".toByteArray()))
    }

    /** The whole reason: the sheet's words carry the figure the snippet never prints. */
    @Test
    fun theArtesaSheetYieldsItsFigure() {
        val content = "(2017 Artesa Tempranillo) Tj (Technical Data ALC: 14.1% by vol. TA: 6.3 g/L) Tj"
        val text = PdfText.extract(pdf("/Filter /FlateDecode" to flate(content)))
        val fact = NearVintage.printedIn(text, 2020)
        assertEquals(2017, fact?.vintage)
        assertEquals(14.1, fact!!.alcohol, 0.001)
    }

    private fun newString(bytes: ByteArray): String = String(bytes, Charsets.ISO_8859_1)
}
