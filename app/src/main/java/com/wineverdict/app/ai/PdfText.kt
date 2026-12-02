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
 * paragraph instead. Bytes decoded as text are binary noise, so the content streams are inflated
 * and only the text they show is kept.
 *
 * 1.2.82 stopped there and still read nothing usable from the real sheets, because the number is
 * split across fonts: the 2017 Artesa sheet draws "14." in one font and the "1" in another whose
 * bytes are glyph codes (`\u0000\u0012`), so the text came out "14. 1" and "201 7" and no figure
 * followed its year. A PDF that embeds subset fonts — most sheets written in InDesign or
 * Illustrator — always does this, and it is what a `/ToUnicode` map is for: `0012` is "1", `0018`
 * is "7". So each page's font resources are resolved, the shown bytes are decoded through the
 * font's own map, and fragments are joined the way the page draws them instead of being spaced
 * apart.
 *
 * It is still a reader, not a renderer: no images, no scanned sheets, no encrypted files, and a
 * font with no ToUnicode map falls back to the code page the bytes name. What it does read is the
 * printed text of an ordinary tech sheet, which is the only thing the lookup asks of it.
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
     * The text the PDF shows, in page order.
     *
     * Empty when the bytes are not a PDF, when it is encrypted, when none of its streams could be
     * read, or when its pages are pictures of text rather than text. Callers cap the length; the
     * lookup reads a few thousand characters, which is the whole of a tech sheet.
     */
    fun extract(bytes: ByteArray): String {
        if (!looksLikePdf(bytes)) return ""
        // Bytes and characters line up one to one in Latin-1, so offsets in the text are offsets
        // in the body and every slice below is a slice of the PDF.
        val raw = String(bytes, Charsets.ISO_8859_1)
        if (raw.take(8192).contains("/Encrypt")) return ""
        val doc = Doc(bytes, raw)
        val pages = doc.objects.keys
            .filter { PAGE in doc.dictOf(it) }
            .sorted()
        if (pages.isEmpty()) return legacy(doc)
        val out = StringBuilder()
        for (page in pages) {
            if (out.length >= MAX_CHARS) break
            val body = doc.dictOf(page)
            val fonts = fontsOf(doc, body)
            val content = doc.refs(body, "Contents").joinToString("\n") { doc.streamOf(it) }
            if (content.isBlank()) continue
            out.append(shown(content, fonts)).append('\n')
        }
        return out.toString()
    }

    private const val MAX_CHARS = 200_000
    private const val MAX_STREAM_BYTES = 1_024 * 1_024
    private const val MAX_RANGE = 1_000

    private val OBJECT = Regex("(\\d+)\\s+\\d+\\s+obj")
    private val PAGE = Regex("/Type\\s*/Page(?![s])")

    /** A text-showing operation: a literal or hex string printed by `Tj`/`'`, or a `TJ` array. */
    private val SHOW = Regex(
        """\((?:\\.|[^()\\])*\)\s*(?:Tj|')|\[(?:[^\[\]]*?)\]\s*TJ|<[0-9A-Fa-f][0-9A-Fa-f\s]*?>\s*Tj""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val LITERAL = Regex("""\((?:\\.|[^()\\])*\)""")
    private val HEX_BODY = Regex("""<[0-9A-Fa-f][0-9A-Fa-f\s]*>""")
    private val INNER = Regex("""\((?:\\.|[^()\\])*\)|<[0-9A-Fa-f][0-9A-Fa-f\s]*>""")

    /** A new line, whatever the position: the two operators that always mean one. */
    private val BREAK = Regex("""\bT\*|\bBT\b|\bET\b""")

    /** A relative move: `tx ty Td`. Only a non-zero `ty` starts a new line. */
    private val MOVE = Regex("""(-?[\d.]+)\s+(-?[\d.]+)\s+T[dD]\b""")

    /** An absolute matrix: `a b c d e f Tm`. `e`/`f` are where the line starts. */
    private val MATRIX = Regex("""(-?[\d.]+)\s+(-?[\d.]+)\s+(-?[\d.]+)\s+(-?[\d.]+)\s+(-?[\d.]+)\s+(-?[\d.]+)\s+Tm\b""")

    /** The font in force for the fragment that follows: `/F1 9.5 Tf`. */
    private val FONT_SET = Regex("""/([A-Za-z0-9]+)\s+[\d.]+\s+Tf""")

    /** One font resource: a name, and the object its `/ToUnicode` CMap is read from. */
    private val FONT_REF = Regex("""/([A-Za-z0-9]+)\s+(\d+)\s+0\s+R""")
    private val CMap_REF = Regex("""/ToUnicode\s+(\d+)\s+0\s+R""")

    /** A font's glyph map and the width of one code in it. */
    private class Font(val map: Map<String, String>, val width: Int)

    /**
     * The PDF's objects, by number.
     *
     * Only what the reader needs: each object's dictionary and the byte range of its stream. The
     * dictionary is where a filter, a `/ToUnicode` reference and a page's `/Resources` live.
     */
    private class Doc(val bytes: ByteArray, val raw: String) {
        class Entry(val dict: String, val start: Int, val end: Int, val stream: Boolean)

        val objects = HashMap<Int, Entry>()

        init {
            for (match in OBJECT.findAll(raw)) {
                val number = match.groupValues[1].toIntOrNull() ?: continue
                val bodyStart = match.range.last + 1
                val bodyEnd = raw.indexOf("endobj", bodyStart)
                if (bodyEnd < 0) continue
                val chunk = raw.substring(bodyStart, bodyEnd)
                val keyword = streamKeyword(chunk)
                if (keyword < 0) {
                    objects[number] = Entry(chunk, 0, 0, false)
                    continue
                }
                val dict = chunk.substring(0, keyword)
                var dataStart = bodyStart + keyword + STREAM.length
                if (raw.startsWith("\r\n", dataStart)) {
                    dataStart += 2
                } else if (dataStart < raw.length && (raw[dataStart] == '\n' || raw[dataStart] == '\r')) {
                    dataStart += 1
                }
                val dataEnd = raw.indexOf(END_STREAM, dataStart).takeIf { it > 0 } ?: dataStart
                objects[number] = Entry(dict, dataStart, dataEnd, true)
            }
        }

        fun dictOf(number: Int): String = objects[number]?.dict.orEmpty()

        /** The stream's text: inflated when the dictionary says Flate, otherwise as written. */
        fun streamOf(number: Int): String {
            val entry = objects[number] ?: return ""
            if (!entry.stream || entry.end <= entry.start) return ""
            val slice = bytes.copyOfRange(entry.start, entry.end)
            val blob = if ("/FlateDecode" in entry.dict) inflate(slice) ?: return "" else slice
            return String(blob, Charsets.ISO_8859_1)
        }

        /** The objects a `/Key` points at: one reference, or an array of them. */
        fun refs(body: String, key: String): List<Int> {
            val at = body.indexOf("/$key")
            if (at < 0) return emptyList()
            var i = at + key.length + 1
            while (i < body.length && body[i].isWhitespace()) i++
            if (i >= body.length) return emptyList()
            if (body[i] == '[') {
                val close = body.indexOf(']', i)
                if (close < 0) return emptyList()
                return REF.findAll(body.substring(i, close)).mapNotNull { it.groupValues[1].toIntOrNull() }
                    .toList()
            }
            if (body.startsWith("<<", i)) return emptyList()
            return REF.find(body.substring(i))?.groupValues?.get(1)?.toIntOrNull()?.let { listOf(it) }
                .orEmpty()
        }
    }

    private const val STREAM = "stream"
    private const val END_STREAM = "endstream"
    private val REF = Regex("(\\d+)\\s+0\\s+R")

    /** The index of a real `stream` keyword in an object body, or -1. */
    private fun streamKeyword(body: String): Int {
        var at = body.indexOf(STREAM)
        while (at >= 0) {
            val before = body.getOrNull(at - 1)
            if (before == null || before == '>' || before.isWhitespace()) return at
            at = body.indexOf(STREAM, at + STREAM.length)
        }
        return -1
    }

    /**
     * The fonts a page draws with, by resource name.
     *
     * `/Resources` and `/Font` may be inline dictionaries or references to objects; both are
     * followed. A font with no `/ToUnicode` is left out, and its text falls back to the code page
     * the bytes name.
     */
    private fun fontsOf(doc: Doc, page: String): Map<String, Font> {
        val resources = valueDict(doc, page, "Resources")
        if (resources.isBlank()) return emptyMap()
        val fonts = valueDict(doc, resources, "Font")
        if (fonts.isBlank()) return emptyMap()
        val out = HashMap<String, Font>()
        for (match in FONT_REF.findAll(fonts)) {
            val name = match.groupValues[1]
            val number = match.groupValues[2].toIntOrNull() ?: continue
            val font = doc.dictOf(number)
            val cmapRef = CMap_REF.find(font)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val map = parseCMap(doc.streamOf(cmapRef))
            if (map.isNotEmpty()) out[name] = Font(map, map.keys.first().length / 2)
        }
        return out
    }

    /** The dictionary a `/Key` names: inline `<<…>>`, or an object it points at. */
    private fun valueDict(doc: Doc, body: String, key: String): String {
        val at = body.indexOf("/$key")
        if (at < 0) return ""
        var i = at + key.length + 1
        while (i < body.length && body[i].isWhitespace()) i++
        if (i >= body.length) return ""
        if (body.startsWith("<<", i)) return balanced(body, i)
        val number = REF.find(body.substring(i))?.groupValues?.get(1)?.toIntOrNull() ?: return ""
        return doc.dictOf(number)
    }

    /** The `<<…>>` at [start], counting nesting so a nested dictionary does not end it early. */
    private fun balanced(text: String, start: Int): String {
        var depth = 0
        var i = start
        while (i < text.length) {
            if (text.startsWith("<<", i)) {
                depth++
                i += 2
            } else if (text.startsWith(">>", i)) {
                depth--
                i += 2
                if (depth == 0) return text.substring(start, i)
            } else {
                i++
            }
        }
        return text.substring(start)
    }

    /**
     * A font's glyph map, from its CMap.
     *
     * Both forms a CMap uses are read: `bfchar` pairs, and `bfrange` runs (each code in the run
     * takes the next character, or the next entry of an array). A map that cannot be read is
     * empty, and its font falls back to the code page.
     */
    private fun parseCMap(text: String): Map<String, String> {
        if (text.isBlank()) return emptyMap()
        val map = HashMap<String, String>()
        for (block in Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
            for (pair in Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>").findAll(block.groupValues[1])) {
                map[pair.groupValues[1].uppercase()] = unicode(pair.groupValues[2])
            }
        }
        for (block in Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
            for (run in Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*(<[0-9A-Fa-f]+>|\\[[^\\]]*\\])")
                .findAll(block.groupValues[1])) {
                val low = run.groupValues[1].toIntOrNull(16) ?: continue
                val high = run.groupValues[2].toIntOrNull(16) ?: continue
                if (high < low || high - low > MAX_RANGE) continue
                val target = run.groupValues[3]
                if (target.startsWith("[")) {
                    val items = Regex("<([0-9A-Fa-f]+)>").findAll(target).map { it.groupValues[1] }.toList()
                    items.forEachIndexed { index, item ->
                        if (low + index <= high) map[code(low + index)] = unicode(item)
                    }
                } else {
                    val base = target.trim('<', '>').toIntOrNull(16) ?: continue
                    for (offset in 0..(high - low)) {
                        map[code(low + offset)] = String(Character.toChars(base + offset))
                    }
                }
            }
        }
        return map
    }

    private fun code(value: Int): String = String.format(java.util.Locale.US, "%04X", value)

    /** A hex target as text: UTF-16 units, as a CMap writes them. */
    private fun unicode(hex: String): String =
        (0 until hex.length / 4).mapNotNull { i ->
            hex.substring(i * 4, i * 4 + 4).toIntOrNull(16)?.let { Character.toChars(it).concatToString() }
        }.joinToString("")

    /**
     * The text a content stream shows.
     *
     * Fragments are joined the way the page draws them, not spaced apart: a font switch in the
     * middle of a number is invisible on the page, so "14." and the next glyph's "1" are one
     * figure. A move between fragments is a word break, and gets the space the page implies.
     */
    private fun shown(content: String, fonts: Map<String, Font>): String {
        val out = StringBuilder()
        var font: Font? = null
        var last = 0
        for (match in SHOW.findAll(content)) {
            val between = content.substring(last, match.range.first)
            FONT_SET.findAll(between).lastOrNull()?.let { font = fonts[it.groupValues[1]] }
            if (breaks(between) && out.isNotEmpty() && !out.last().isWhitespace()) {
                out.append(' ')
            }
            last = match.range.last + 1
            val text = show(match.value, font)
            if (text.isNotBlank()) out.append(text)
        }
        return out.toString()
    }

    /**
     * Whether the page started a new line between two fragments.
     *
     * A horizontal nudge is kerning, not a word break: the real sheets place each fragment with
     * `Td` at the same baseline, and treating that as a break is what put a space inside "14.1"
     * and "2017". Only a changed baseline does.
     */
    private fun breaks(between: String): Boolean {
        if (BREAK.containsMatchIn(between)) return true
        if (MOVE.findAll(between).any { it.groupValues[2].toDoubleOrNull()?.let { dy -> kotlin.math.abs(dy) > 0.01 } == true }) {
            return true
        }
        return MATRIX.findAll(between).any { matrix ->
            val baseline = matrix.groupValues[6].toDoubleOrNull() ?: 0.0
            kotlin.math.abs(baseline) > 0.01
        }
    }

    /** One shown string, decoded through the font in force. */
    private fun show(value: String, font: Font?): String {
        val bytes = when {
            value.startsWith("[") -> {
                val buffer = ByteArrayOutputStream()
                for (part in INNER.findAll(value)) {
                    val piece = part.value
                    buffer.write(if (piece.startsWith("<")) hex(piece) else literal(piece))
                }
                buffer.toByteArray()
            }

            value.startsWith("<") -> hex(HEX_BODY.find(value)?.value.orEmpty())
            else -> literal(LITERAL.find(value)?.value.orEmpty())
        }
        return decode(bytes, font)
    }

    /**
     * The bytes as text: through the glyph map when the font has one, otherwise as the code page
     * the bytes name. An unmapped glyph is dropped rather than guessed — a wrong character in a
     * figure is worse than a missing one.
     */
    private fun decode(bytes: ByteArray, font: Font?): String {
        if (font == null || font.map.isEmpty()) {
            return String(bytes, Charset.forName("windows-1252"))
        }
        val width = font.width.coerceAtLeast(1)
        val out = StringBuilder()
        var i = 0
        while (i + width <= bytes.size) {
            val key = buildString {
                for (b in i until i + width) append(String.format(java.util.Locale.US, "%02X", bytes[b]))
            }
            font.map[key]?.let { out.append(it) }
            i += width
        }
        return out.toString()
    }

    /** A `(...)` literal with its escapes resolved: `\\(`, `\\)`, `\n` and octal bytes. */
    private fun literal(literal: String): ByteArray {
        if (literal.length < 2) return ByteArray(0)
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
        return bytes.toByteArray()
    }

    /** A `<...>` hex string: pairs of nibbles, a trailing lone nibble read as if followed by 0. */
    private fun hex(hex: String): ByteArray {
        val digits = hex.filter { it != '<' && it != '>' && !it.isWhitespace() }
        if (digits.isEmpty()) return ByteArray(0)
        val padded = if (digits.length % 2 == 1) digits + "0" else digits
        return ByteArray(padded.length / 2) { k ->
            val high = padded[k * 2].digitToIntOrNull(16) ?: 0
            val low = padded[k * 2 + 1].digitToIntOrNull(16) ?: 0
            ((high shl 4) + low).toByte()
        }
    }

    /**
     * Every readable stream when no page object was found.
     *
     * A hand-made PDF can carry its content without a page tree; the fallback keeps those files
     * reading the way they did before fonts were followed, spacing fragments apart because there
     * is no font to say whether they touch.
     */
    private fun legacy(doc: Doc): String {
        val out = StringBuilder()
        for (number in doc.objects.keys.sorted()) {
            if (out.length >= MAX_CHARS) break
            val text = doc.streamOf(number)
            if (text.isBlank()) continue
            val shownText = shown(text, emptyMap())
            if (shownText.isNotBlank()) out.append(shownText).append('\n')
        }
        return out.toString()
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
}
