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
 *
 * The first version of this reader still found nothing on the real sheets: they draw the figure
 * across two fonts, and the digits are glyph codes (`0x0012` is "1" through the font's
 * `/ToUnicode` map). The `cidPdf` fixture below is that shape exactly, so the test fails the way
 * the phone did if font maps stop being followed.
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
        val cut = String(bytes, Charsets.ISO_8859_1)
            .substringBefore("endstream").toByteArray(Charsets.ISO_8859_1)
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

    /**
     * A page whose fonts are subset, the way the real sheets are: `/F1` is a plain font that
     * writes "ALC: 14.", and `/F2` is an Identity-encoded font whose bytes are glyph codes, where
     * `0012` means "1" and `0018` means "7". Read as bytes, the figure is "14. 1" and the year
     * "201 7" — which is exactly what the phone showed.
     */
    private fun cidPdf(content: ByteArray, cmap: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun write(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))
        fun streamObject(number: Int, data: ByteArray) {
            val packed = flate(String(data, Charsets.ISO_8859_1))
            write("$number 0 obj\n<< /Length ${packed.size} /Filter /FlateDecode >>\nstream\n")
            out.write(packed)
            write("\nendstream\nendobj\n")
        }
        write("%PDF-1.4\n")
        write("1 0 obj\n<< /Type /Pages /Kids [2 0 R] /Count 1 >>\nendobj\n")
        write(
            "2 0 obj\n<< /Type /Page /Parent 1 0 R /Resources << /Font << /F1 3 0 R /F2 5 0 R >> >>" +
                " /Contents 4 0 R >>\nendobj\n"
        )
        write("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")
        streamObject(4, content)
        write(
            "5 0 obj\n<< /Type /Font /Subtype /Type0 /BaseFont /ABCDEF+Minion /Encoding /Identity-H" +
                " /ToUnicode 6 0 R >>\nendobj\n"
        )
        streamObject(6, cmap.toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    private val artesaCmap = """
        /CIDInit /ProcSet findresource begin
        12 dict begin
        begincmap
        /CMapType 2 def
        1 begincodespacerange
        <0000><ffff>
        endcodespacerange
        2 beginbfrange
        <0012><0012><0031>
        <0018><0018><0037>
        endbfrange
        endcmap
        end end
    """.trimIndent()

    /** The content the real sheet uses: "14." in one font, the "1" in another. */
    private val splitContent = "BT /F1 9 Tf (ALC: 14.)Tj /F2 9 Tf (\u0000\u0012)Tj /F1 9 Tf" +
        " (% by vol.; )Tj (Harvest September 201)Tj /F2 9 Tf (\u0000\u0018)Tj ET"

    /** The split figure and the split year come back whole, through the font's own map. */
    @Test
    fun subsetFontGlyphsAreDecodedThroughTheirUnicodeMap() {
        val text = PdfText.extract(cidPdf(splitContent.toByteArray(Charsets.ISO_8859_1), artesaCmap))
        assertTrue(text, text.contains("ALC: 14.1% by vol."))
        assertTrue(text, text.contains("September 2017"))
    }

    /** The whole reason for following fonts: the figure reaches the reader that needs it. */
    @Test
    fun theDecodedSheetYieldsTheYearAndTheFigure() {
        val text = PdfText.extract(cidPdf(splitContent.toByteArray(Charsets.ISO_8859_1), artesaCmap))
        val fact = NearVintage.printedIn(text, 2020)
        assertEquals(2017, fact?.vintage)
        assertEquals(14.1, fact!!.alcohol, 0.001)
    }

    /** A page with no font map still reads, on the code page its bytes name. */
    @Test
    fun aPageWithoutAFontMapFallsBackToTheCodePage() {
        val content = "BT (Napa Valley Tempranillo, 2020) Tj ET"
        val text = PdfText.extract(cidPdf(content.toByteArray(Charsets.ISO_8859_1), artesaCmap))
        assertTrue(text, text.contains("Napa Valley Tempranillo"))
    }
}
