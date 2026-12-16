package com.snaptext.ocr

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Recognition language. */
enum class OcrLanguage {
    KOREAN,
    ENGLISH,
}

data class OcrTimings(
    val detMs: Long,
    val clsMs: Long,
    val recMs: Long,
    val totalMs: Long,
)

/** One detected text line with its location in the source image. */
data class OcrPiece(val box: TextBox, val text: String)

data class OcrResult(
    val text: String,
    val pieces: List<OcrPiece>,
    val boxCount: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val timings: OcrTimings,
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

    fun scaled(sx: Float, sy: Float) = TextBox(corners.map { Pt(it.x * sx, it.y * sy) }, score)
}

internal fun dist(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)

/**
 * Joins recognised pieces into lines: pieces whose vertical centres are close share a line.
 * With [mergeParagraphs], a line that runs to the right edge of the text block is treated as
 * wrapped and joined with the next line (so a paragraph comes out as one line).
 */
fun joinLines(items: List<Pair<TextBox, String>>, mergeParagraphs: Boolean = false): String {
    if (items.isEmpty()) return ""
    val lines = ArrayList<MutableList<Pair<TextBox, String>>>()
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
    val texts = lines.map { l -> l.sortedBy { it.first.minX }.joinToString(" ") { it.second } }
    if (!mergeParagraphs || lines.size < 2) return texts.joinToString("\n")

    class Geo(val left: Float, val right: Float, val top: Float, val bottom: Float) {
        val h get() = bottom - top
    }
    val geo = lines.map { l ->
        val cs = l.flatMap { it.first.corners }
        Geo(cs.minOf { it.x }, cs.maxOf { it.x }, cs.minOf { it.y }, cs.maxOf { it.y })
    }
    val blockLeft = geo.minOf { it.left }
    val blockRight = geo.maxOf { it.right }
    val sb = StringBuilder(texts[0])
    for (i in 1 until lines.size) {
        val prev = geo[i - 1]
        val cur = geo[i]
        val h = max(1f, min(prev.h, cur.h))
        val prevReachesEdge = prev.right >= blockRight - 2f * h
        val curStartsAtLeft = cur.left <= blockLeft + 1.5f * h
        val closeBelow = cur.top - prev.bottom < 0.8f * h
        val similarSize = max(prev.h, cur.h) / h < 1.5f
        val endsSentence = texts[i - 1].trimEnd().lastOrNull()?.let { it in ".:!?。" } ?: false
        if (prevReachesEdge && curStartsAtLeft && closeBelow && similarSize && !endsSentence) {
            if (sb.endsWith("-") && texts[i - 1].length > 1 && texts[i - 1][texts[i - 1].length - 2].isLetter()) {
                sb.setLength(sb.length - 1) // re-join an English word split by a hyphen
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
