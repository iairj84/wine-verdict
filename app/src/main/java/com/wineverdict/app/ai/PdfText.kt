package com.wineverdict.app.ai

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.InflaterInputStream

/**
 * The words inside a tech-sheet PDF, without a PDF library.
 *
 * A wine search answers mostly in tech sheets, and a tech sheet is a PDF: the figure the lookup
 * wants ("ALC: 14.1% by vol.") is printed inside it while the search snippet carries the vineyard
 * paragraph instead — which is how the 2020 Artesa card showed a refusal about the 2016 and 2017
 * sheets while the 2017 sheet's own figure sat one request away. Bytes decoded as text are binary
 * noise, so the content streams are inflated instead and only the text they show is kept. Text
 * showing is what `Tj` and `TJ` mean, so a scanned sheet still reads as nothing and the lookup
 * falls back the way it always did.
 */
internal object PdfText {

    /** A body that starts a PDF rather than a page. */
    fun looksLikePdf(bytes: ByteArray): Boolean {
        if (bytes.size < 5) return false
        return bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[4] == '-'.code.toByte()
    }

    /**
     * The text the PDF's content streams show, in stream order.
     *
     * Empty when the bytes are not a PDF, when it is encrypted, when none of its streams could be
     * read, or when its pages are pictures of text rather than text. Only FlateDecode streams are
     * inflated and only parenthesised and hex strings shown by a text operator are kept — font
     * tables and binary live outside the streams and are never read. Callers cap the length; the
     * scan reads a few thousand characters, which is the whole of a tech sheet.
     */
    fun extract(bytes: ByteArray): String {
        if (!looksLikePdf(bytes)) return ""
        // Bytes and characters line up one to one in Latin-1, so every index below is both.
        val raw = String(bytes, Charsets.ISO_8859_1)
        if (raw.take(8192).contains("/Encrypt")) return ""
        val out = StringBuilder()
        var at = 0
        while (at < raw.length && out.length < MAX_CHARS) {
            val keyword = raw.indexOf(STREAM_KEYWORD, at)
            if (keyword < 0) break
            if (keyword > 0 && raw[keyword - 1] != '>' && !raw[keyword - 1].isWhitespace()) {
                // "upstream", "endstream" or words inside the content, not the keyword.
                at = keyword + STREAM_KEYWORD.length
                continue
            }
            var dataStart = keyword + STREAM_KEYWORD.length
            if (raw.startsWith("\r\n", dataStart)) {
                dataStart += 2
            } else if (dataStart < raw.length && (raw[dataStart] == '\n' || raw[dataStart] == '\r')) {
                dataStart += 1
            } else {
                // "stream" inside the content, not the keyword that opens one.
                at = keyword + STREAM_KEYWORD.length
                continue
            }
            // The dictionary that opens this stream: the nearest "<<", which the current object's
            // own nested dictionaries cannot hide — the filter the stream was written with is in it.
            val dictStart = raw.lastIndexOf("<<", keyword).takeIf { it >= 0 }
                ?: maxOf(0, keyword - 4000)
            val read = readStream(bytes, raw, dataStart, raw.substring(dictStart, keyword))
            if (read == null) {
                at = dataStart
                continue
            }
            appendShown(read.second, out)
            out.append('\n')
            at = read.first
        }
        return out.toString()
    }

    private const val MAX_CHARS = 200_000
    private const val MAX_STREAM_BYTES = 1024 * 1024
    private const val STREAM_KEYWORD = "stream"
    private const val END_KEYWORD = "endstream"

    /** Filters beside FlateDecode that this reader does not decode: images, fax, encryption. */
    private val UNSUPPORTED = listOf(
        "/DCTDecode", "/CCITTFaxDecode", "/LZWDecode", "/ASCII85Decode", "/Crypt", "/JBIG2Decode"
    )

    /** A text-showing operation: a literal or hex string printed by `Tj`, `'`, or a `TJ` array. */
    private val SHOW = Regex(
        """\((?:\\.|[^()\\])*\)\s*(?:Tj|')|\[(?:[^\[\]]*?)\]\s*TJ|<([0-9A-Fa-f][0-9A-Fa-f\s]*?)\>\s*Tj""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val LITERAL = Regex("""\((?:\\.|[^()\\])*\)""")
    private val HEX_BODY = Regex("""<[0-9A-Fa-f][0-9A-Fa-f\\s]*>""")
    private val INNER_PART = Regex("""\((?:\\.|[^()\\])*\)|<[0-9A-Fa-f][0-9A-Fa-f\s]*>""")

    /**
     * The stream's text and the index just past it. A stream can name the end keyword inside a
     * string it shows, so for compressed streams the right end is the one whose bytes inflate —
     * a wrong cut is not valid zlib. An uncompressed stream cannot be checked that way and takes
     * the first end, which is what a tech sheet's content streams are.
     */
    private fun readStream(bytes: ByteArray, raw: String, dataStart: Int, dict: String): Pair<Int, String>? {
        val flate = dict.contains("/FlateDecode")
        if (!flate) {
            if (dict.contains("/Filter")) return null
            val end = raw.indexOf(END_KEYWORD, dataStart)
            if (end < 0) return null
            return end + END_KEYWORD.length to
                String(bytes, dataStart, end - dataStart, Charsets.ISO_8859_1)
        }
        if (UNSUPPORTED.any { dict.contains(it) }) return null
        var end = raw.indexOf(END_KEYWORD, dataStart)
        var tried = 0
        while (end >= 0 && tried < 5) {
            val inflated = inflate(bytes.copyOfRange(dataStart, end))
            if (inflated != null) {
                return end + END_KEYWORD.length to String(inflated, Charsets.ISO_8859_1)
            }
            end = raw.indexOf(END_KEYWORD, end + 1)
            tried++
        }
        return null
    }

    private fun inflate(slice: ByteArray): ByteArray? {
        if (slice.isEmpty() || slice.size > MAX_STREAM_BYTES) return null
        return try {
            InflaterInputStream(ByteArrayInputStream(slice)).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                var total = 0
                while (total < MAX_STREAM_BYTES) {
                    val n = input.read(buf, 0, minOf(buf.size, MAX_STREAM_BYTES - total))
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toByteArray()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** The shown strings in content order: kerning arrays join tight, operations join spaced. */
    private fun appendShown(content: String, out: StringBuilder) {
        for (match in SHOW.findAll(content)) {
            val value = match.value
            val text = when {
                value.startsWith("[") -> INNER_PART.findAll(value).joinToString("") { part ->
                    val piece = part.value
                    if (piece.startsWith("<")) decodeHex(piece) else decodeLiteral(piece)
                }

                value.startsWith("<") -> decodeHex(HEX_BODY.find(value)?.value.orEmpty())
                else -> LITERAL.find(value)?.value?.let { decodeLiteral(it) } ?: continue
            }
            if (text.isNotBlank()) {
                if (out.isNotEmpty() && out.last() != '\n') out.append(' ')
                out.append(text.trim())
            }
        }
    }

    /** A `(...)` literal with its escapes resolved: `\\(`, `\\)`, `\n` and octal bytes. */
    private fun decodeLiteral(literal: String): String {
        val body = literal.substring(1, literal.length - 1)
        val bytes = ByteArrayOutputStream()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c != '\\' || i + 1 >= body.length) {
                bytes.write(c.code and 0xFF)
                i++
                continue
            }
            when (val n = body[i + 1]) {
                'n' -> {
                    bytes.write('\n'.code)
                    i += 2
                }

                'r' -> {
                    bytes.write('\r'.code)
                    i += 2
                }

                't' -> {
                    bytes.write('\t'.code)
                    i += 2
                }

                'b' -> {
                    bytes.write('\b'.code)
                    i += 2
                }

                'f' -> {
                    bytes.write(0x0C)
                    i += 2
                }

                '(', ')', '\\' -> {
                    bytes.write(n.code)
                    i += 2
                }

                '\n' -> i += 2
                '\r' -> i += if (i + 2 < body.length && body[i + 2] == '\n') 3 else 2
                in '0'..'7' -> {
                    var j = i + 1
                    var value = 0
                    while (j < body.length && j < i + 4 && body[j] in '0'..'7') {
                        value = value * 8 + (body[j] - '0')
                        j++
                    }
                    bytes.write(value and 0xFF)
                    i = j
                }

                else -> {
                    bytes.write(n.code and 0xFF)
                    i += 2
                }
            }
        }
        return decodeBytes(bytes.toByteArray())
    }

    /** A `<...>` hex string: pairs of nibbles, with a trailing lone nibble read as if followed by 0. */
    private fun decodeHex(hex: String): String {
        val digits = hex.filter { it != '<' && it != '>' && !it.isWhitespace() }
        val padded = if (digits.length % 2 == 1) digits + "0" else digits
        val bytes = ByteArray(padded.length / 2) { k ->
            ((padded[k * 2].digitToInt(16) shl 4) + padded[k * 2 + 1].digitToInt(16)).toByte()
        }
        return decodeBytes(bytes)
    }

    /**
     * The string's bytes as the sheet wrote them: a BOM means UTF-16BE, otherwise the Windows
     * code page the PDF text encodings match.
     */
    private fun decodeBytes(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return String(bytes, Charset.forName("windows-1252"))
    }
}
