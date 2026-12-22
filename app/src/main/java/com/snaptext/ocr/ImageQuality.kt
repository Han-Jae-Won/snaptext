package com.snaptext.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Cheap image checks and fixes that run before or alongside OCR. */
internal object ImageQuality {
    class Stats(val mean: Float, val low: Int, val high: Int, val blurVariance: Float) {
        /** Dark photo or a washed-out / yellowed page with little contrast. */
        val needsEnhance get() = mean < 95f || high - low < 110
    }

    /** Scales so the long side is at most [maxSide]; returns [src] itself when it is already small enough. */
    fun scaledTo(src: Bitmap, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxSide) return src
        val s = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(src, (src.width * s).roundToInt(), (src.height * s).roundToInt(), true)
    }

    fun scaledBy(src: Bitmap, f: Float): Bitmap =
        Bitmap.createScaledBitmap(src, max(1, (src.width * f).roundToInt()), max(1, (src.height * f).roundToInt()), true)

    /**
     * Brightness, contrast (2nd and 98th percentile of luminance) and sharpness (variance of the
     * Laplacian on the central area), measured on a small copy.
     */
    fun stats(src: Bitmap): Stats {
        val small = scaledTo(src, 640)
        val w = small.width
        val h = small.height
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        val lum = IntArray(px.size)
        val hist = IntArray(256)
        var sum = 0L
        for (i in px.indices) {
            val c = px[i]
            val y = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
            lum[i] = y
            hist[y]++
            sum += y
        }
        fun percentile(p: Float): Int {
            val target = (px.size * p).toLong()
            var acc = 0L
            for (v in 0..255) {
                acc += hist[v]
                if (acc >= target) return v
            }
            return 255
        }
        // Laplacian variance over the middle 60% (edges are often background or table).
        val x0 = (w * 0.2f).toInt().coerceAtLeast(1)
        val x1 = (w * 0.8f).toInt().coerceAtMost(w - 2)
        val y0 = (h * 0.2f).toInt().coerceAtLeast(1)
        val y1 = (h * 0.8f).toInt().coerceAtMost(h - 2)
        var n = 0
        var s1 = 0.0
        var s2 = 0.0
        for (y in y0..y1) for (x in x0..x1) {
            val i = y * w + x
            val l = (lum[i - 1] + lum[i + 1] + lum[i - w] + lum[i + w] - 4 * lum[i]).toDouble()
            s1 += l
            s2 += l * l
            n++
        }
        val variance = if (n == 0) 0.0 else s2 / n - (s1 / n) * (s1 / n)
        return Stats(sum.toFloat() / max(1, px.size), percentile(0.02f), percentile(0.98f), variance.toFloat())
    }

    /** Grey copy with the contrast stretched so the page is white and the ink is black. */
    fun enhanced(src: Bitmap, stats: Stats): Bitmap {
        val lo = min(stats.low, 200).toFloat()
        val hi = max(stats.high, (lo + 40).toInt()).toFloat()
        val k = 255f / (hi - lo)
        val gray = ColorMatrix().apply { setSaturation(0f) }
        val stretch = ColorMatrix(
            floatArrayOf(
                k, 0f, 0f, 0f, -lo * k,
                0f, k, 0f, 0f, -lo * k,
                0f, 0f, k, 0f, -lo * k,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        gray.postConcat(stretch)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(gray) })
        return out
    }

    /** Like [scaledBy], but shrinks in halves so thin strokes such as # aren't lost to aliasing. */
    fun scaledSmooth(src: Bitmap, f: Float): Bitmap {
        var cur = src
        var left = f
        while (left < 0.5f) {
            val half = scaledBy(cur, 0.5f)
            if (cur !== src) cur.recycle()
            cur = half
            left *= 2f
        }
        val out = scaledBy(cur, left)
        if (cur !== src && cur !== out) cur.recycle()
        return out
    }

    /** Slightly blurred copy (down to 60% and back up). */
    fun softened(src: Bitmap): Bitmap {
        val small = scaledBy(src, 0.6f)
        val out = Bitmap.createScaledBitmap(small, src.width, src.height, true)
        if (small !== src && small !== out) small.recycle()
        return out
    }

    /** Sharpness below this (at 640px) means the shot is shaken or out of focus. */
    const val BLURRY_VARIANCE = 30f
    const val SOFT_VARIANCE = 70f
}
