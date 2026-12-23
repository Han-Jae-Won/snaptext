package com.snaptext.ocr

import kotlin.math.max

/** Lifts a signature off the paper: pixels in, transparent pixels out. Plain Kotlin, so it can be unit-tested. */
class SignatureCut private constructor(
    /** ARGB, trimmed to the signature. */
    val px: IntArray,
    val w: Int,
    val h: Int,
    /** Where the signature was in the picture. */
    val left: Int,
    val top: Int,
) {
    companion object {
        /** Weaker traces than this are left out. */
        private const val FAINT = 32
        private const val MIN_INK = 36

        /** Null when there is no ink. The ink gets one even colour: its own, or black with [black]. */
        fun of(px: IntArray, w: Int, h: Int, black: Boolean = false): SignatureCut? {
            if (w < 8 || h < 8) return null
            val map = InkMap.onPaper(px, w, h)
            val ink = map.inkLevel() ?: return null
            if (ink < MIN_INK) return null
            // Soft edges: from clearly paper to clearly ink.
            val lo = max(map.noise, ink / 5)
            val hi = max(lo + 1, ink / 2)
            val alpha = IntArray(px.size) { ((map.strength[it] - lo) * 255 / (hi - lo)).coerceIn(0, 255) }
            dropSpecks(alpha, w, h)

            var x0 = w
            var x1 = -1
            var y0 = h
            var y1 = -1
            var red = 0L
            var green = 0L
            var blue = 0L
            var n = 0L
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (alpha[i] == 0) continue
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
                if (alpha[i] == 255) {
                    red += (px[i] shr 16) and 0xFF
                    green += (px[i] shr 8) and 0xFF
                    blue += px[i] and 0xFF
                    n++
                }
            }
            if (x1 < 0 || n == 0L) return null
            val color = if (black) 0 else ((red / n).toInt() shl 16) or ((green / n).toInt() shl 8) or (blue / n).toInt()
            val pad = max(4, max(x1 - x0, y1 - y0) / 40)
            val outW = x1 - x0 + 1 + 2 * pad
            val outH = y1 - y0 + 1 + 2 * pad
            // Bare pixels carry the ink colour too, so no dark or light rim shows when the image is scaled.
            val out = IntArray(outW * outH) { color }
            for (y in y0..y1) for (x in x0..x1) {
                out[(y - y0 + pad) * outW + x - x0 + pad] = (alpha[y * w + x] shl 24) or color
            }
            return SignatureCut(out, outW, outH, x0 - pad, y0 - pad)
        }

        /** Clears faint traces, and dust: connected spots that are tiny next to the whole signature. */
        private fun dropSpecks(alpha: IntArray, w: Int, h: Int) {
            val seen = BooleanArray(alpha.size)
            val queue = IntArray(alpha.size)
            val spots = ArrayList<IntArray>()
            for (start in alpha.indices) {
                if (seen[start] || alpha[start] < FAINT) continue
                var head = 0
                var tail = 0
                queue[tail++] = start
                seen[start] = true
                while (head < tail) {
                    val i = queue[head++]
                    val x = i % w
                    val y = i / w
                    for (ny in max(0, y - 1)..minOf(h - 1, y + 1)) for (nx in max(0, x - 1)..minOf(w - 1, x + 1)) {
                        val j = ny * w + nx
                        if (!seen[j] && alpha[j] >= FAINT) {
                            seen[j] = true
                            queue[tail++] = j
                        }
                    }
                }
                spots += queue.copyOf(tail)
            }
            for (i in alpha.indices) if (!seen[i]) alpha[i] = 0
            val least = max(6, spots.sumOf { it.size } / 500)
            spots.filter { it.size < least }.forEach { spot -> spot.forEach { alpha[it] = 0 } }
        }
    }
}
