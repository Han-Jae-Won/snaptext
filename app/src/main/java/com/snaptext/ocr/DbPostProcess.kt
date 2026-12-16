package com.snaptext.ocr

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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
 * Pure-Kotlin port of the DBNet post-processing used by PaddleOCR / RapidOCR:
 * threshold -> dilate -> connected regions -> min-area rotated rect -> score filter -> unclip.
 * Kept free of Android classes so it can be unit-tested on the JVM.
 */
class DbPostProcess(
    private val thresh: Float = 0.3f,
    private val boxThresh: Float = 0.5f,
    private val unclipRatio: Float = 1.6f,
    private val minSize: Float = 3f,
    private val maxCandidates: Int = 1000,
) {
    /** [prob] is the det model output (h*w, row major). Returns boxes in [prob] coordinates. */
    fun boxes(prob: FloatArray, w: Int, h: Int): List<TextBox> {
        val bin = BooleanArray(w * h) { prob[it] > thresh }
        val mask = dilate(bin, w, h)
        val labels = IntArray(w * h)
        val out = ArrayList<TextBox>()
        val stack = IntArray(w * h)
        var nextLabel = 0

        for (start in 0 until w * h) {
            if (!mask[start] || labels[start] != 0) continue
            if (nextLabel >= maxCandidates) break
            nextLabel++
            // Flood fill (8-connected, like cv2.findContours external contours).
            val rowMin = HashMap<Int, Int>()
            val rowMax = HashMap<Int, Int>()
            var count = 0
            var sp = 0
            stack[sp++] = start
            labels[start] = nextLabel
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                count++
                rowMin[y] = min(rowMin[y] ?: x, x)
                rowMax[y] = max(rowMax[y] ?: x, x)
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= h) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx < 0 || nx >= w) continue
                        val q = ny * w + nx
                        if (mask[q] && labels[q] == 0) {
                            labels[q] = nextLabel
                            stack[sp++] = q
                        }
                    }
                }
            }
            if (count < 4) continue

            val pts = ArrayList<Pt>(rowMin.size * 2)
            for ((y, x0) in rowMin) {
                pts += Pt(x0.toFloat(), y.toFloat())
                pts += Pt(rowMax.getValue(y).toFloat(), y.toFloat())
            }
            val rect = minAreaRect(convexHull(pts)) ?: continue
            if (min(rect.w, rect.h) < minSize) continue
            // Mean probability over the whole rect (PaddleOCR "fast" box score), not just the
            // above-threshold pixels: weak, patchy regions (icons, noise) score low and are dropped.
            val score = rectScore(prob, w, h, rect)
            if (score < boxThresh) continue

            // Unclip: offset the polygon outwards by d = A * ratio / L.
            val area = rect.w * rect.h
            val perimeter = 2f * (rect.w + rect.h)
            val d = area * unclipRatio / perimeter
            val grown = rect.copy(w = rect.w + 2 * d, h = rect.h + 2 * d)
            if (min(grown.w, grown.h) < minSize + 2) continue

            out += grown.toTextBox(score, w.toFloat(), h.toFloat())
        }
        return out
    }

    private fun rectScore(prob: FloatArray, w: Int, h: Int, r: RotRect): Float {
        val ux = cos(r.angle); val uy = sin(r.angle)
        val ext = (abs(r.w * ux) + abs(r.h * uy)) / 2 + 1
        val eyt = (abs(r.w * uy) + abs(r.h * ux)) / 2 + 1
        val x0 = max(0, (r.cx - ext).toInt()); val x1 = min(w - 1, (r.cx + ext).toInt())
        val y0 = max(0, (r.cy - eyt).toInt()); val y1 = min(h - 1, (r.cy + eyt).toInt())
        var sum = 0.0
        var n = 0
        for (y in y0..y1) for (x in x0..x1) {
            val dx = x - r.cx; val dy = y - r.cy
            if (abs(dx * ux + dy * uy) <= r.w / 2 && abs(-dx * uy + dy * ux) <= r.h / 2) {
                sum += prob[y * w + x]; n++
            }
        }
        return if (n == 0) 0f else (sum / n).toFloat()
    }

    private fun dilate(src: BooleanArray, w: Int, h: Int): BooleanArray {
        // 2x2 kernel, same as PaddleOCR's use_dilation.
        val dst = src.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            if (src[y * w + x]) continue
            if ((x > 0 && src[y * w + x - 1]) ||
                (y > 0 && src[(y - 1) * w + x]) ||
                (x > 0 && y > 0 && src[(y - 1) * w + x - 1])
            ) dst[y * w + x] = true
        }
        return dst
    }

    companion object {
        /** Andrew's monotone chain. */
        fun convexHull(points: List<Pt>): List<Pt> {
            val p = points.distinct().sortedWith(compareBy<Pt> { it.x }.thenBy { it.y })
            if (p.size < 3) return p
            fun cross(o: Pt, a: Pt, b: Pt) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
            val lower = ArrayList<Pt>()
            for (pt in p) {
                while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), pt) <= 0) lower.removeAt(lower.size - 1)
                lower += pt
            }
            val upper = ArrayList<Pt>()
            for (pt in p.asReversed()) {
                while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), pt) <= 0) upper.removeAt(upper.size - 1)
                upper += pt
            }
            lower.removeAt(lower.size - 1)
            upper.removeAt(upper.size - 1)
            return lower + upper
        }

        /** Minimum-area enclosing rectangle by checking each hull edge direction. */
        fun minAreaRect(hull: List<Pt>): RotRect? {
            if (hull.isEmpty()) return null
            if (hull.size < 3) {
                // Degenerate (a line). Treat as 1px thick.
                val a = hull.first()
                val b = hull.last()
                val len = dist(a, b) + 1f
                val ang = atan2(b.y - a.y, b.x - a.x)
                return RotRect((a.x + b.x) / 2, (a.y + b.y) / 2, len, 1f, ang)
            }
            var best: RotRect? = null
            var bestArea = Float.MAX_VALUE
            for (i in hull.indices) {
                val a = hull[i]
                val b = hull[(i + 1) % hull.size]
                val ang = atan2(b.y - a.y, b.x - a.x)
                val ux = cos(ang); val uy = sin(ang)
                var minU = Float.MAX_VALUE; var maxU = -Float.MAX_VALUE
                var minV = Float.MAX_VALUE; var maxV = -Float.MAX_VALUE
                for (q in hull) {
                    val u = q.x * ux + q.y * uy
                    val v = -q.x * uy + q.y * ux
                    if (u < minU) minU = u; if (u > maxU) maxU = u
                    if (v < minV) minV = v; if (v > maxV) maxV = v
                }
                // +1 so a box covers whole pixels, not just pixel centres.
                val rw = maxU - minU + 1f
                val rh = maxV - minV + 1f
                val area = rw * rh
                if (area < bestArea) {
                    bestArea = area
                    val cu = (minU + maxU) / 2
                    val cv = (minV + maxV) / 2
                    best = RotRect(cu * ux - cv * uy, cu * uy + cv * ux, rw, rh, ang)
                }
            }
            return best
        }
    }
}

/** Rotated rectangle: centre, size along its own axes, and angle of the w-axis (radians). */
data class RotRect(val cx: Float, val cy: Float, val w: Float, val h: Float, val angle: Float) {
    fun toTextBox(score: Float, maxX: Float, maxY: Float): TextBox {
        var ux = cos(angle); var uy = sin(angle)
        var vx = -uy; var vy = ux
        var hw = w / 2; var hh = h / 2
        // Make "u" the more horizontal axis, pointing right; "v" pointing down.
        if (abs(ux) < abs(vx)) {
            val tx = ux; val ty = uy
            ux = vx; uy = vy; vx = tx; vy = ty
            val t = hw; hw = hh; hh = t
        }
        if (ux < 0) { ux = -ux; uy = -uy }
        if (vy < 0) { vx = -vx; vy = -vy }
        fun c(su: Float, sv: Float) = Pt(
            (cx + su * hw * ux + sv * hh * vx).coerceIn(0f, maxX),
            (cy + su * hw * uy + sv * hh * vy).coerceIn(0f, maxY),
        )
        return TextBox(listOf(c(-1f, -1f), c(1f, -1f), c(1f, 1f), c(-1f, 1f)), score)
    }
}

/** Reading order: top-to-bottom, then left-to-right for boxes on the same line (PaddleOCR's sorted_boxes). */
fun sortBoxes(boxes: List<TextBox>): List<TextBox> {
    val s = boxes.sortedWith(compareBy<TextBox> { it.minY }.thenBy { it.minX }).toMutableList()
    for (i in 0 until s.size - 1) {
        var j = i
        while (j >= 0 && abs(s[j + 1].minY - s[j].minY) < 10 && s[j + 1].minX < s[j].minX) {
            val t = s[j]; s[j] = s[j + 1]; s[j + 1] = t
            j--
        }
    }
    return s
}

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

/** Greedy CTC decode. [chars] index 0 is the blank. */
fun ctcDecode(logits: FloatArray, offset: Int, steps: Int, classes: Int, chars: List<String>): Pair<String, Float> {
    val sb = StringBuilder()
    var last = -1
    var confSum = 0f
    var n = 0
    for (t in 0 until steps) {
        val base = offset + t * classes
        var best = 0
        var bestV = logits[base]
        for (c in 1 until classes) {
            val v = logits[base + c]
            if (v > bestV) { bestV = v; best = c }
        }
        if (best != 0 && best != last && best < chars.size) {
            sb.append(chars[best])
            confSum += bestV
            n++
        }
        last = best
    }
    return sb.toString() to (if (n > 0) confSum / n else 0f)
}
