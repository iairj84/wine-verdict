package com.wineverdict.app.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A PDF is not a page.
 *
 * A wine search returns tech sheets as PDFs — several of them, from other producers — and the
 * fetch machinary decodes the bytes as text: strip the tags out of that and it is a wall of
 * binary. Handed it as page text, the model reports that the text describes another wine, which
 * is true of the noise and useless to the reader. It gets its snippet instead.
 */
class WebLookupTextTest {

    private val lookup = WebLookup()

    @Test
    fun aPdfIsNotAPage() {
        assertFalse(lookup.looksLikeHtml("%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nstream"))
    }

    @Test
    fun binaryIsNotAPage() {
        assertFalse(lookup.looksLikeHtml("\u0000\u0001\u0002%\u0012\u0003"))
    }

    @Test
    fun anHtmlPageIsOne() {
        assertTrue(lookup.looksLikeHtml("<!DOCTYPE html><html><head><title>Wine</title></head></html>"))
    }

    @Test
    fun nothingFetchedIsNotAPage() {
        assertFalse(lookup.looksLikeHtml(""))
        assertFalse(lookup.looksLikeHtml("   \n\t "))
    }

    @Test
    fun aPageThatStartsWithItsOwnMarkupIsStillOne() {
        assertTrue(lookup.looksLikeHtml("\n  <html lang=\"en\"><body>2023 Viognier</body></html>"))
    }
}
