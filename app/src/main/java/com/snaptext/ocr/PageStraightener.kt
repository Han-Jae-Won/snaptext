package com.snaptext.ocr

import android.graphics.Bitmap
import android.graphics.Matrix
import java.util.stream.IntStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Finds the page in a photo and flattens it, as if it had been scanned. */
internal object PageStraightener {
    private const val TILE = 256

    /** Looks for a page in [src]; the corners come back in [src] pixels, after turning it by [rotation] degrees. */
    fun find(src: Bitmap, rotation: Int = 0): PageQuad? {
        val f = PageDetector.SIDE.toFloat() / max(src.width, src.height)
        val small = if (f < 1f) ImageQuality.scaledSmooth(src, f) else src
        val w = small.width
        val h = small.height
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        val turned = rotation == 90 || rotation == 270
        val outW = if (turned) h else w
        val outH = if (turned) w else h
        val lum = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) {
            val c = px[y * w + x]
            val to = when (rotation) {
                90 -> x * outW + (h - 1 - y)
                180 -> (h - 1 - y) * outW + (w - 1 - x)
                270 -> (w - 1 - x) * outW + y
                else -> y * outW + x
            }
            lum[to] = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }
        return PageDetector.find(lum, outW, outH)?.scaled(src.width.toFloat() / w)
    }

    /** Cuts [quad] out of [src] and stretches it into an upright rectangle. Null when [wanted] turns false on the way. */
    fun flatten(src: Bitmap, quad: PageQuad, wanted: () -> Boolean = { true }): Bitmap? {
        val (tl, tr, br, bl) = quad.corners
        var w = max(dist(tl, tr), dist(bl, br))
        var h = max(dist(tl, bl), dist(tr, br))
        // Keep the longer-looking side and stretch the other, so no detail is lost.
        val aspect = quad.aspect(src.width, src.height)
        if (w / h > aspect) h = w / aspect else w = h * aspect
        val shrink = min(1f, max(src.width, src.height) / max(w, h))
        w *= shrink
        h *= shrink
        // Trims a hair off each side, so no strip of the desk shows.
        val e = max(w, h) * 0.004f
        val from = quad.corners.flatMap { listOf(it.x, it.y) }.toFloatArray()
        val m = Matrix()
        check(m.setPolyToPoly(from, 0, floatArrayOf(-e, -e, w + e, -e, w + e, h + e, -e, h + e), 0, 4)) { "bad page corners" }
        val out = Bitmap.createBitmap(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val back = Matrix()
        check(m.invert(back)) { "bad page corners" }
        val k = FloatArray(9).also(back::getValues)
        val cols = (out.width + TILE - 1) / TILE
        val rows = (out.height + TILE - 1) / TILE
        // Drawing with a perspective matrix on a Canvas takes most of the time of a text read, so the pixels
        // are moved by hand: small tiles keep the memory low and let every core help.
        IntStream.range(0, cols * rows).parallel().forEach { i ->
            if (wanted()) copyTile(src, out, k, i % cols * TILE, i / cols * TILE)
        }
        if (wanted()) return out
        out.recycle()
        return null
    }

    /** Fills one tile of [out]; [k] maps its pixels back to [src]. Blends the four nearest pixels. */
    private fun copyTile(src: Bitmap, out: Bitmap, k: FloatArray, left: Int, top: Int) {
        val w = min(TILE, out.width - left)
        val h = min(TILE, out.height - top)
        fun srcX(x: Int, y: Int) = (k[0] * x + k[1] * y + k[2]) / (k[6] * x + k[7] * y + k[8])
        fun srcY(x: Int, y: Int) = (k[3] * x + k[4] * y + k[5]) / (k[6] * x + k[7] * y + k[8])

        // The part of the photo this tile comes from (straight lines stay straight, so its corners bound it).
        val xs = floatArrayOf(srcX(left, top), srcX(left + w, top), srcX(left, top + h), srcX(left + w, top + h))
        val ys = floatArrayOf(srcY(left, top), srcY(left + w, top), srcY(left, top + h), srcY(left + w, top + h))
        val x0 = (xs.min().toInt() - 1).coerceIn(0, src.width - 2)
        val y0 = (ys.min().toInt() - 1).coerceIn(0, src.height - 2)
        val sw = (xs.max().toInt() + 3).coerceIn(x0 + 2, src.width) - x0
        val sh = (ys.max().toInt() + 3).coerceIn(y0 + 2, src.height) - y0
        val from = IntArray(sw * sh)
        src.getPixels(from, 0, sw, x0, y0, sw, sh)

        val to = IntArray(w * h)
        val maxX = (sw - 1) * 256 - 1
        val maxY = (sh - 1) * 256 - 1
        for (y in 0 until h) for (x in 0 until w) {
            // Position in 1/256 pixels; a corner just outside the photo repeats its edge.
            val px = ((srcX(left + x, top + y) - x0) * 256f).toInt().coerceIn(0, maxX)
            val py = ((srcY(left + x, top + y) - y0) * 256f).toInt().coerceIn(0, maxY)
            val fx = px and 0xFF
            val fy = py and 0xFF
            val i = (py shr 8) * sw + (px shr 8)
            val a = from[i]
            val b = from[i + 1]
            val c = from[i + sw]
            val d = from[i + sw + 1]
            val wd = fx * fy
            val wb = fx * 256 - wd
            val wc = fy * 256 - wd
            val wa = 65536 - wb - wc - wd
            fun mix(shift: Int) = (
                (a shr shift and 0xFF) * wa + (b shr shift and 0xFF) * wb +
                    (c shr shift and 0xFF) * wc + (d shr shift and 0xFF) * wd
                ) shr 16
            to[y * w + x] = (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
        out.setPixels(to, 0, w, left, top, w, h)
    }
}

/**
 * Whether cutting the photo down to [page] keeps its text. A line crossing the outline means the outline
 * is wrong; a good share of text outside means there is more to read than this one page (an open book,
 * two receipts). A few stray letters, such as a keyboard next to the page, are fine.
 */
internal fun pageKeepsText(page: PageQuad, pieces: List<OcrPiece>, margin: Float): Boolean {
    var outside = 0
    var total = 0
    for (p in pieces) {
        val n = p.text.count { !it.isWhitespace() }
        total += n
        val inside = p.box.corners.count { page.contains(it, margin) }
        if (inside in 1..3) return false
        if (inside == 0) outside += n
    }
    return outside <= max(2, total / 20)
}
