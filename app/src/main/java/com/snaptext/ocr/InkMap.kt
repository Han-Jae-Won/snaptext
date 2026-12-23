package com.snaptext.ocr

import kotlin.math.max
import kotlin.math.min

/**
 * How much each pixel stands out from the surface behind it (0 = bare paper or board), in plain Kotlin so it can
 * be unit-tested. Shadows, glare and yellowed paper change slowly, so they belong to the surface and drop out.
 */
class InkMap private constructor(
    val strength: IntArray,
    val w: Int,
    val h: Int,
    /** Light strokes on a dark surface, such as chalk. */
    val lightOnDark: Boolean,
    /** Differences up to this are grain of the surface. */
    val noise: Int,
) {
    /** How strong the ink typically is (the upper class of Otsu's split of what is above the noise), or null without any. */
    fun inkLevel(): Int? {
        val hist = IntArray(256)
        for (s in strength) if (s > noise) hist[s]++
        val total = hist.sumOf { it.toLong() }
        if (total == 0L) return null
        val sum = hist.indices.sumOf { it.toLong() * hist[it] }
        var below = 0L
        var sumBelow = 0L
        var best = -1.0
        var level = 0.0
        for (t in 0..254) {
            below += hist[t]
            sumBelow += t.toLong() * hist[t]
            if (below == 0L || below == total) continue
            val above = (sum - sumBelow).toDouble() / (total - below)
            val gap = above - sumBelow.toDouble() / below
            val between = below.toDouble() * (total - below) * gap * gap
            if (between > best) {
                best = between
                level = above
            }
        }
        // Everything equally strong: there is nothing to split.
        return if (best < 0) (sum / total).toInt() else level.toInt()
    }

    /** Dark ink on plain white, which is what text recognition reads best. */
    fun blackOnWhite(): IntArray {
        val full = max(noise + 24, percentile(strength, 0.99f, above = noise))
        return IntArray(strength.size) { i ->
            val v = 255 - ((strength[i] - noise) * 255 / (full - noise)).coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    companion object {
        private const val CELLS = 24
        private const val MIN_CELL = 12
        /** Pixels closer to the surface than this are never ink. */
        private const val MIN_NOISE = 14

        /** Ink darker than the paper around it, for a signature. */
        fun onPaper(px: IntArray, w: Int, h: Int) = build(px, w, h, surface(px, w, h, 0.7f), light = false)

        /** Marker on a whiteboard or chalk on a blackboard, whichever the picture shows. */
        fun onBoard(px: IntArray, w: Int, h: Int): InkMap {
            val board = surface(px, w, h, 0.5f)
            val dark = build(px, w, h, board, light = false)
            if (board.brightness() > DARK_BOARD) return dark
            val light = build(px, w, h, board, light = true)
            fun ink(m: InkMap) = m.strength.sumOf { max(0, it - MIN_NOISE).toLong() }
            return if (ink(light) > ink(dark)) light else dark
        }

        private const val DARK_BOARD = 140

        /** The bare surface per channel, sampled on a coarse grid. */
        private class Surface(val cell: Int, val cols: Int, val rows: Int, val v: Array<IntArray>) {
            fun brightness(): Int {
                val all = IntArray(cols * rows) { (v[0][it] * 299 + v[1][it] * 587 + v[2][it] * 114) / 1000 }
                return all.sorted()[all.size / 2]
            }
        }

        /** [level]: where the surface sits among the pixels of a cell (0.5 = the median). */
        private fun surface(px: IntArray, w: Int, h: Int, level: Float): Surface {
            val cell = max(MIN_CELL, max(w, h) / CELLS)
            val cols = (w + cell - 1) / cell
            val rows = (h + cell - 1) / cell
            val v = Array(3) { IntArray(cols * rows) }
            val hist = Array(3) { IntArray(256) }
            for (r in 0 until rows) for (c in 0 until cols) {
                hist.forEach { it.fill(0) }
                // Looks one cell further on every side, so a thick stroke does not pass for the surface.
                val x0 = max(0, (c - 1) * cell)
                val x1 = min(w, (c + 2) * cell)
                val y0 = max(0, (r - 1) * cell)
                val y1 = min(h, (r + 2) * cell)
                var n = 0
                for (y in y0 until y1 step 2) for (x in x0 until x1 step 2) {
                    val p = px[y * w + x]
                    hist[0][(p shr 16) and 0xFF]++
                    hist[1][(p shr 8) and 0xFF]++
                    hist[2][p and 0xFF]++
                    n++
                }
                for (ch in 0..2) v[ch][r * cols + c] = rank(hist[ch], (n * level).toInt())
            }
            return Surface(cell, cols, rows, v)
        }

        private fun rank(hist: IntArray, target: Int): Int {
            var acc = 0
            for (i in hist.indices) {
                acc += hist[i]
                if (acc > target) return i
            }
            return 255
        }

        private fun build(px: IntArray, w: Int, h: Int, s: Surface, light: Boolean): InkMap {
            val out = IntArray(px.size)
            for (y in 0 until h) {
                val gy = ((y + 0.5f) / s.cell - 0.5f).coerceIn(0f, (s.rows - 1).toFloat())
                val r0 = gy.toInt()
                val r1 = min(r0 + 1, s.rows - 1)
                val fy = ((gy - r0) * 256).toInt()
                for (x in 0 until w) {
                    val gx = ((x + 0.5f) / s.cell - 0.5f).coerceIn(0f, (s.cols - 1).toFloat())
                    val c0 = gx.toInt()
                    val c1 = min(c0 + 1, s.cols - 1)
                    val fx = ((gx - c0) * 256).toInt()
                    val p = px[y * w + x]
                    var most = 0
                    // The channel that differs most: blue ink hardly shows in blue, red ink hardly in red.
                    for (ch in 0..2) {
                        val g = s.v[ch]
                        val top = g[r0 * s.cols + c0] * (256 - fx) + g[r0 * s.cols + c1] * fx
                        val bottom = g[r1 * s.cols + c0] * (256 - fx) + g[r1 * s.cols + c1] * fx
                        val base = (top * (256 - fy) + bottom * fy) shr 16
                        val value = (p shr (16 - 8 * ch)) and 0xFF
                        most = max(most, if (light) value - base else base - value)
                    }
                    out[y * w + x] = most
                }
            }
            // Most of the picture is surface, so its spread shows how grainy the surface is.
            val noise = max(MIN_NOISE, min(60, percentile(out, 0.5f) * 3))
            return InkMap(out, w, h, light, noise)
        }

        private fun percentile(values: IntArray, p: Float, above: Int = -1): Int {
            val hist = IntArray(256)
            for (v in values) if (v > above) hist[v]++
            val n = hist.sum()
            return if (n == 0) 0 else rank(hist, (n * p).toInt().coerceAtMost(n - 1))
        }
    }
}
