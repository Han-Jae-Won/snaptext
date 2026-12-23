package com.snaptext.ocr

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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
        val rowMin = IntArray(h)
        val rowMax = IntArray(h)
        var nextLabel = 0

        for (start in 0 until w * h) {
            if (!mask[start] || labels[start] != 0) continue
            if (nextLabel >= maxCandidates) break
            nextLabel++
            // Flood fill (8-connected, like cv2.findContours external contours).
            rowMin.fill(Int.MAX_VALUE)
            rowMax.fill(-1)
            var count = 0
            var sp = 0
            stack[sp++] = start
            labels[start] = nextLabel
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                count++
                rowMin[y] = min(rowMin[y], x)
                rowMax[y] = max(rowMax[y], x)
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

            val pts = ArrayList<Pt>()
            for (y in 0 until h) {
                if (rowMax[y] < 0) continue
                pts += Pt(rowMin[y].toFloat(), y.toFloat())
                pts += Pt(rowMax[y].toFloat(), y.toFloat())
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
