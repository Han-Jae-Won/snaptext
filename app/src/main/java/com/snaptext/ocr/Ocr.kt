package com.snaptext.ocr

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Recognition language. */
enum class OcrLanguage {
    KOREAN,
    ENGLISH,
}

/** One detected text line with its location in the source image. */
data class OcrPiece(val box: TextBox, val text: String, val words: List<OcrWord> = emptyList())

/** One space-separated word of a line, with its own box. */
data class OcrWord(val box: TextBox, val text: String)

data class OcrResult(
    val text: String,
    val pieces: List<OcrPiece>,
    val boxCount: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val elapsedMs: Long,
    /** The photo looks shaken or out of focus, so the text may be wrong. */
    val blurry: Boolean = false,
    /** Read by the handwriting model instead of ML Kit. */
    val handwriting: Boolean = false,
)

/** A point in image coordinates. */
data class Pt(val x: Float, val y: Float)

/**
 * A rotated text box. Corners are ordered top-left, top-right, bottom-right, bottom-left
 * (as seen when the text is read left to right).
 */
data class TextBox(val corners: List<Pt>, val score: Float) {
    val width: Float get() = max(dist(corners[0], corners[1]), dist(corners[3], corners[2]))
    val height: Float get() = max(dist(corners[0], corners[3]), dist(corners[1], corners[2]))
    val centerY: Float get() = corners.sumOf { it.y.toDouble() }.toFloat() / 4f
    val minX: Float get() = corners.minOf { it.x }
    val minY: Float get() = corners.minOf { it.y }
    val maxX: Float get() = corners.maxOf { it.x }
    val maxY: Float get() = corners.maxOf { it.y }
}

internal fun dist(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)

/**
 * Turns recognised pieces into text in reading order.
 *
 * 1. Straightens the boxes by the page's dominant text angle, so a photo taken at a slant still
 *    groups its rows correctly.
 * 2. Splits the page into bands (at large vertical gaps) and bands into columns (at clear
 *    vertical gutters), so two-column pages are read column by column instead of mixing the
 *    columns row by row. Gutters between short, row-aligned cells (receipts, forms, tables) are
 *    not treated as columns, so those still read row by row.
 * 3. Within each region, pieces whose vertical centres are close share a line. With
 *    [mergeParagraphs], a line that runs to the right edge of its region is treated as wrapped and
 *    joined with the next line (so a paragraph comes out as one line).
 */
fun joinLines(items: List<Pair<TextBox, String>>, mergeParagraphs: Boolean = false): String {
    if (items.isEmpty()) return ""
    val upright = deskew(items)
    val lineH = median(upright.map { it.first.height }).coerceAtLeast(1f)
    val layout = Layout(lineH)
    val regions = layout.regions(upright, 0)
    if (!layout.splitColumns || regions.size < 2) return joinRegion(upright, mergeParagraphs)
    return regions.joinToString("\n") { joinRegion(it, mergeParagraphs) }
}

private typealias Item = Pair<TextBox, String>

/** One line of text and how tall it was written. */
data class TextLine(val text: String, val height: Float)

/** The lines in the reading order of [joinLines], never merged into paragraphs. */
fun readingLines(items: List<Pair<TextBox, String>>): List<TextLine> {
    if (items.isEmpty()) return emptyList()
    val upright = deskew(items)
    val layout = Layout(median(upright.map { it.first.height }).coerceAtLeast(1f))
    val regions = layout.regions(upright, 0)
    return (if (layout.splitColumns) regions else listOf(upright)).flatMap(::groupRows).map { row ->
        TextLine(row.sortedBy { it.first.minX }.joinToString(" ") { it.second }, median(row.map { it.first.height }))
    }
}

/**
 * Text for pasting into a spreadsheet: one row per line, with a tab wherever the pieces of a row
 * are clearly apart (separate cells), so receipts and tables land in separate columns.
 */
fun joinLinesAsTable(items: List<Pair<TextBox, String>>): String {
    if (items.isEmpty()) return ""
    val upright = deskew(items)
    val lineH = median(upright.map { it.first.height }).coerceAtLeast(1f)
    return groupRows(upright).joinToString("\n") { row ->
        val sorted = row.sortedBy { it.first.minX }
        val sb = StringBuilder(sorted[0].second.trim())
        for (i in 1 until sorted.size) {
            val gap = sorted[i].first.minX - sorted[i - 1].first.maxX
            sb.append(if (gap > lineH) '\t' else ' ').append(sorted[i].second.trim())
        }
        sb.toString()
    }
}

/** The pieces row by row, each row from left to right; the pieces keep their own boxes. */
fun rowsOf(pieces: List<OcrPiece>): List<List<OcrPiece>> {
    if (pieces.isEmpty()) return emptyList()
    val upright = deskew(pieces.map { it.box to it.text })
    // The index stands in for the text, to find the piece again.
    return groupRows(upright.mapIndexed { i, (box, _) -> box to i.toString() })
        .map { row -> row.sortedBy { it.first.minX }.map { pieces[it.second.toInt()] } }
}

/** Groups pieces into rows: pieces whose vertical centres are close share a row. */
private fun groupRows(items: List<Item>): List<List<Item>> {
    val lines = ArrayList<MutableList<Item>>()
    for (item in items.sortedBy { it.first.centerY }) {
        val line = lines.lastOrNull()
        if (line != null) {
            val ref = line.last().first
            if (abs(item.first.centerY - ref.centerY) < 0.5f * min(ref.height, item.first.height)) {
                line += item
                continue
            }
        }
        lines += mutableListOf(item)
    }
    return lines
}

private fun median(values: List<Float>): Float {
    if (values.isEmpty()) return 0f
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
}

/** Text direction of a box (top-left to top-right edge), in radians. */
internal fun TextBox.angle(): Float = atan2(corners[1].y - corners[0].y, corners[1].x - corners[0].x)

/**
 * Rotates every box by minus the page's dominant text angle (median over wide boxes), so text
 * rows become horizontal. Only used for layout: the boxes shown on screen are not changed.
 */
internal fun deskew(items: List<Item>): List<Item> {
    val a = pageAngle(items.map { it.first })
    if (abs(a) < MIN_DESKEW_RAD) return items
    val c = cos(a)
    val s = sin(a)
    return items.map { (box, text) ->
        TextBox(box.corners.map { Pt(it.x * c + it.y * s, -it.x * s + it.y * c) }, box.score) to text
    }
}

/** The page's dominant text angle, in radians. */
internal fun pageAngle(boxes: List<TextBox>): Float =
    median(boxes.filter { it.width >= 2f * it.height }.ifEmpty { boxes }.map { it.angle() })

private const val MIN_DESKEW_RAD = 0.0087f // about 0.5 degrees

private class Layout(val lineH: Float) {
    /** True once any region was split into columns. */
    var splitColumns = false

    fun regions(items: List<Item>, depth: Int): List<List<Item>> {
        if (depth > 6 || items.size < 2) return listOf(items)
        val bands = bands(items)
        if (bands.size > 1) return bands.flatMap { regions(it, depth + 1) }
        val cols = columns(items) ?: return listOf(items)
        splitColumns = true
        return cols.flatMap { regions(it, depth + 1) }
    }

    /** Splits at vertical gaps too big to belong to one paragraph. */
    private fun bands(items: List<Item>): List<List<Item>> {
        val out = ArrayList<MutableList<Item>>()
        var bottom = Float.NEGATIVE_INFINITY
        for (item in items.sortedBy { it.first.minY }) {
            val box = item.first
            if (out.isEmpty() || box.minY > bottom + 0.8f * lineH) out += mutableListOf(item) else out.last() += item
            bottom = max(bottom, box.maxY)
        }
        return out
    }

    /** Splits at vertical gutters, unless the sides look like table cells that belong to the same rows. */
    private fun columns(items: List<Item>): List<List<Item>>? {
        val sorted = items.sortedBy { it.first.minX }
        val groups = ArrayList<MutableList<Item>>()
        var right = Float.NEGATIVE_INFINITY
        for (item in sorted) {
            val box = item.first
            if (groups.isEmpty() || box.minX - right < lineH) {
                if (groups.isEmpty()) groups += mutableListOf(item) else groups.last() += item
            } else {
                groups += mutableListOf(item)
            }
            right = max(right, box.maxX)
        }
        if (groups.size < 2) return null
        for (i in 0 until groups.size - 1) {
            if (!looksLikeColumns(groups[i], groups[i + 1])) return null
        }
        return groups
    }

    private fun looksLikeColumns(left: List<Item>, right: List<Item>): Boolean {
        val (few, many) = if (left.size <= right.size) left to right else right to left
        val aligned = few.count { a ->
            many.any { b -> abs(a.first.centerY - b.first.centerY) < 0.5f * min(a.first.height, b.first.height) }
        }
        val rowAligned = aligned >= 0.5f * few.size
        if (!rowAligned) return true
        // Rows line up: still columns if both sides are full lines of prose, not short cells.
        fun prose(side: List<Item>) = side.size >= 2 && median(side.map { it.first.width }) > 6f * lineH
        return prose(left) && prose(right)
    }
}

/** The start of something new, never the rest of a wrapped line: "날짜: ", "- ", "1. ", "제2조", a link. */
private val ownLineStart = Regex("""^\s*(?:\p{L}[\p{L}\p{N} ]{0,9}\s?[:：](?!/)|[-•·▪※]\s?\p{L}|\d{1,2}[.)]\s|제\s?\d+\s?조[\s(]|https?://|www\.)""")

/** A phone number, an account or an email closes its line. */
private val contactEnd = Regex("""(?:\d-\d{3,}|\S@\S+\.\p{L}+)\s*$""")
private val amountEnd = Regex("""\d{1,3}(?:,\d{3})+\s*원?\s*$""")

private fun startsOwnLine(previous: String, line: String) = ownLineStart.containsMatchIn(line) ||
    contactEnd.containsMatchIn(previous) || amountEnd.containsMatchIn(previous) && amountEnd.containsMatchIn(line)

/** Whether a row has cells far apart, such as an item and its price; running text never does. */
private fun hasCells(row: List<Item>): Boolean {
    val sorted = row.map { it.first }.sortedBy { it.minX }
    return sorted.zipWithNext().any { (a, b) -> b.minX - a.maxX > 2f * max(a.height, b.height) }
}

/**
 * Joins one region: pieces whose vertical centres are close share a line. With [mergeParagraphs],
 * a line that runs to the right edge of the region is treated as wrapped and joined with the next.
 * Rows of a receipt or table, labelled lines and list items reach the edge as well, but stay lines of their own.
 */
private fun joinRegion(items: List<Item>, mergeParagraphs: Boolean): String {
    if (items.isEmpty()) return ""
    val lines = groupRows(items)
    val texts = lines.map { l -> l.sortedBy { it.first.minX }.joinToString(" ") { it.second } }
    if (!mergeParagraphs || lines.size < 2) return texts.joinToString("\n")

    class Geo(val left: Float, val right: Float, val top: Float, val bottom: Float) {
        val h get() = bottom - top
    }
    val geo = lines.map { l ->
        val cs = l.flatMap { it.first.corners }
        Geo(cs.minOf { it.x }, cs.maxOf { it.x }, cs.minOf { it.y }, cs.maxOf { it.y })
    }
    val cells = lines.map(::hasCells)
    val blockLeft = geo.minOf { it.left }
    val blockRight = geo.maxOf { it.right }
    val typicalH = median(geo.map { it.h })
    // A narrow region (short list items, table cells) is never a wrapped paragraph.
    if (blockRight - blockLeft < 8f * typicalH) return texts.joinToString("\n")
    val sb = StringBuilder(texts[0])
    for (i in 1 until lines.size) {
        val prev = geo[i - 1]
        val cur = geo[i]
        val h = max(1f, min(prev.h, cur.h))
        val prevReachesEdge = prev.right >= blockRight - 2f * h
        val curStartsAtLeft = cur.left <= blockLeft + 1.5f * h
        val closeBelow = cur.top - prev.bottom < 0.8f * h
        val similarSize = max(prev.h, cur.h) / h < 1.5f
        val prevTrimmed = texts[i - 1].trimEnd()
        val endsSentence = prevTrimmed.lastOrNull()?.let { it in ".:!?。" } ?: false
        val separate = cells[i - 1] || cells[i] || startsOwnLine(prevTrimmed, texts[i])
        if (prevReachesEdge && curStartsAtLeft && closeBelow && similarSize && !endsSentence && !separate) {
            if (prevTrimmed.endsWith("-") && prevTrimmed.length > 1 && prevTrimmed[prevTrimmed.length - 2].isLetter()) {
                val trailingSpaces = texts[i - 1].length - prevTrimmed.length
                sb.setLength(sb.length - trailingSpaces - 1) // re-join an English word split by a hyphen
            } else {
                sb.append(' ')
            }
        } else {
            sb.append('\n')
        }
        sb.append(texts[i])
    }
    return sb.toString()
}


// ---------------------------------------------------------------- Recognition quality helpers

internal fun hasHangul(s: String) = s.any { it in '가'..'힣' || it in 'ㄱ'..'ㅣ' }

private fun visibleLength(s: String) = s.count { !it.isWhitespace() }

/**
 * How good a recognition pass looks: characters read, weighted by confidence. Tiny fragments
 * (one or two characters) count little, since they are usually noise such as screen moiré.
 */
fun textScore(pieces: List<OcrPiece>): Float = pieces.sumOf { p ->
    val n = visibleLength(p.text)
    val conf = if (p.box.score > 0f) p.box.score else 0.8f
    (n * conf * if (n <= 2) 0.3f else 1f).toDouble()
}.toFloat()

/** True when a pass found nothing, mostly fragments, or low-confidence lines: worth trying a variant. */
fun looksPoor(pieces: List<OcrPiece>): Boolean {
    if (pieces.isEmpty()) return true
    val fragments = pieces.count { visibleLength(it.text) <= 2 }
    if (fragments >= 3 && fragments > 0.35f * pieces.size) return true
    val scored = pieces.filter { it.box.score > 0f }
    return scored.size >= 3 && scored.map { it.box.score }.average() < 0.6
}

/** Many lines that are mostly fragments: typical of moiré stripes on a photographed screen. */
fun looksFragmented(pieces: List<OcrPiece>): Boolean {
    val fragments = pieces.count { visibleLength(it.text) <= 2 }
    return fragments >= 4 && fragments > 0.35f * pieces.size
}

private fun TextBox.bounds(): FloatArray =
    floatArrayOf(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })

internal fun iou(a: TextBox, b: TextBox): Float {
    val p = a.bounds()
    val q = b.bounds()
    val iw = min(p[2], q[2]) - max(p[0], q[0])
    val ih = min(p[3], q[3]) - max(p[1], q[1])
    if (iw <= 0f || ih <= 0f) return 0f
    val inter = iw * ih
    val union = (p[2] - p[0]) * (p[3] - p[1]) + (q[2] - q[0]) * (q[3] - q[1]) - inter
    return if (union <= 0f) 0f else inter / union
}

/**
 * For lines with no Hangul (URLs, emails, codes, English), the Latin-only engine is often more
 * accurate. Each such Korean-engine line takes the overlapping Latin line's text when it is at
 * least as confident.
 */
fun mergeLatinLines(korean: List<OcrPiece>, latin: List<OcrPiece>): List<OcrPiece> = korean.map { k ->
    if (hasHangul(k.text)) return@map k
    val best = latin.maxByOrNull { iou(k.box, it.box) } ?: return@map k
    if (iou(k.box, best.box) < 0.5f || best.text.isBlank() || hasHangul(best.text)) return@map k
    if (best.box.score + 0.02f >= k.box.score) OcrPiece(k.box.copy(score = max(k.box.score, best.box.score)), best.text) else k
}

private val numberishToken = Regex("""[0-9A-Za-z|][0-9A-Za-z|,.\-:/]*[0-9A-Za-z|]""")
private val numberShape = Regex("""[0-9]+(?:[,.\-:/][0-9]+)*""")

private fun toDigitLookalike(c: Char): Char = when (c) {
    'O', 'o', 'D' -> '0'
    'I', 'l', '|' -> '1'
    'S', 's' -> '5'
    'B' -> '8'
    'Z' -> '2'
    else -> c
}

/**
 * Fixes letters that OCR often reads in place of digits, only inside tokens that are clearly numbers
 * (phone numbers, amounts, accounts, dates): O/o/D->0, I/l/|->1, S/s->5, B->8, Z->2.
 * A token qualifies when, after the swap, it is digits (optionally grouped by , . - : /), and it
 * already had real digits: at least two, and either a separator or at most a quarter letters.
 * Even then each group between separators is fixed on its own (see [fixDigitGroup]), so names and
 * codes such as ISO-9001, B-52 or DB2-10 keep their letters.
 */
fun fixDigits(text: String): String = splitMobile.replace(fixLookalikes(text)) { m ->
    val (head, a, b, tail) = m.destructured
    if (a.length + b.length in 3..4) "$head$a$b$tail" else m.value
}

/** A mobile number with a stray space in its middle group: "010-1 234-5678". */
private val splitMobile = Regex("""(?<![\d-])(01[016789]-)(\d{1,3}) (\d{1,3})(-\d{4})(?![\d-])""")

private fun fixLookalikes(text: String): String = numberishToken.replace(text) { m ->
    val t = m.value
    val swapped = t.map(::toDigitLookalike).joinToString("")
    if (swapped == t || !numberShape.matches(swapped)) return@replace t
    val digits = t.count { it.isDigit() }
    val letters = t.count { !it.isDigit() && it.isLetterOrDigit() || it == '|' }
    val hasSeparator = t.any { it in ",.-:/" }
    val alnum = digits + letters
    val ok = digits >= 2 && (hasSeparator || (alnum >= 4 && letters * 4 <= alnum))
    if (!ok) return@replace t
    digitGroup.replace(t) { g -> fixDigitGroup(g.value, first = g.range.first == 0) }
}

/** A host never holds a comma: "https://example,com/notice" was read from a small dot. */
fun fixLinks(text: String): String = linkHost.replace(text) { it.value.replace(',', '.') }

private val linkHost = Regex("""(?i)\b(?:https?://|www[.,])[a-z0-9-]+(?:[.,][a-z0-9-]+)+""")

private val digitGroup = Regex("""[^,.\-:/]+""")

private fun isZeroLetter(c: Char) = c == 'O' || c == 'o'

/**
 * One group of a number token. O/o becomes 0 when the group has a real digit (O1O, 2O26), or when the
 * whole group is O's after an earlier group (13,OOO). Any other lookalike (I, l, |, S, B, Z, D)
 * becomes a digit only when it sits between digits (1l23). A group with no real digit (ISO, B, IS)
 * is a word or code prefix and stays as it is.
 */
internal fun fixDigitGroup(g: String, first: Boolean): String {
    if (g.none { it.isDigit() }) {
        return if (!first && g.all(::isZeroLetter)) "0".repeat(g.length) else g
    }
    fun digitish(i: Int) = i in g.indices && (g[i].isDigit() || isZeroLetter(g[i]))
    return g.mapIndexed { i, c ->
        when {
            c.isDigit() -> c
            isZeroLetter(c) -> '0'
            digitish(i - 1) && digitish(i + 1) -> toDigitLookalike(c)
            else -> c
        }
    }.joinToString("")
}

/** Median line height of a pass, in that pass's pixels (0 when nothing was read). */
fun medianLineHeight(pieces: List<OcrPiece>): Float = median(pieces.map { it.box.height })

/** Scales every box by [f] (to map a pass on a resized image back to the original). */
fun List<OcrPiece>.scaled(f: Float): List<OcrPiece> = if (f == 1f) this else map { p ->
    OcrPiece(p.box.scaled(f), p.text, p.words.map { OcrWord(it.box.scaled(f), it.text) })
}

internal fun TextBox.shifted(dx: Float, dy: Float) = TextBox(corners.map { Pt(it.x + dx, it.y + dy) }, score)

private fun TextBox.scaled(f: Float) = TextBox(corners.map { Pt(it.x * f, it.y * f) }, score)

/**
 * The host to show for a link read from a QR code, or null when it isn't a plain http(s) address
 * with a host (then the code is treated as text). The whole host is shown, never cut, so that
 * naver.com.login-check.example can't pass for naver.com.
 */
fun qrLinkHost(url: String): String? {
    val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "http" && scheme != "https") return null
    return uri.host?.takeIf { it.isNotBlank() }?.lowercase()
}

/** A warning to show before opening a QR link, or null when nothing looks off. */
fun qrLinkWarning(url: String): String? {
    val host = qrLinkHost(url) ?: return null
    return when {
        host.split('.').any { it.startsWith("xn--") } -> "주소에 다른 나라 글자가 섞여 있어요. 비슷하게 생긴 가짜 사이트일 수 있어요."
        url.trim().startsWith("http://", ignoreCase = true) -> "암호화되지 않은(http) 주소예요. 로그인이나 결제는 하지 마세요."
        else -> null
    }
}
