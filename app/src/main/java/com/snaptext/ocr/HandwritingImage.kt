package com.snaptext.ocr

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Pixel work for the handwriting reader, in plain Kotlin so it can be unit-tested on the JVM.
 * Resizing and sampling follow OpenCV's conventions, because the models were trained on images made that way.
 */
class RgbImage(val px: IntArray, val w: Int, val h: Int) {

    /**
     * The upright cut-out of [box]. Its corners are in reading order, so a box whose first corner is, say,
     * the top right of a sideways photo comes out turned the right way.
     */
    fun cut(box: TextBox): RgbImage {
        val cw = max(1, box.width.toInt())
        val ch = max(1, box.height.toInt())
        val (a, b, c, d) = box.corners
        val out = IntArray(cw * ch)
        for (y in 0 until ch) {
            val v = y / ch.toFloat()
            val x0 = a.x + (d.x - a.x) * v
            val y0 = a.y + (d.y - a.y) * v
            val dx = (b.x + (c.x - b.x) * v - x0) / cw
            val dy = (b.y + (c.y - b.y) * v - y0) / cw
            for (x in 0 until cw) out[y * cw + x] = sample(x0 + dx * x, y0 + dy * x)
        }
        return RgbImage(out, cw, ch)
    }

    /** Columns [from] until [to]. */
    fun columns(from: Int, to: Int): RgbImage {
        val cw = to - from
        val out = IntArray(cw * h)
        for (y in 0 until h) System.arraycopy(px, y * w + from, out, y * cw, cw)
        return RgbImage(out, cw, h)
    }

    fun resized(nw: Int, nh: Int): RgbImage {
        if (nw == w && nh == h) return this
        val out = IntArray(nw * nh)
        val sx = w.toFloat() / nw
        val sy = h.toFloat() / nh
        for (y in 0 until nh) {
            val fy = (y + 0.5f) * sy - 0.5f
            for (x in 0 until nw) out[y * nw + x] = sample((x + 0.5f) * sx - 0.5f, fy)
        }
        return RgbImage(out, nw, nh)
    }

    /** Bilinear; outside the image the nearest edge pixel counts. */
    private fun sample(x: Float, y: Float): Int {
        val cx = x.coerceIn(0f, (w - 1).toFloat())
        val cy = y.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val fx = ((cx - x0) * 256).toInt()
        val fy = ((cy - y0) * 256).toInt()
        val p = px[y0 * w + x0]
        val q = px[y0 * w + x1]
        val r = px[y1 * w + x0]
        val s = px[y1 * w + x1]
        fun mix(shift: Int): Int {
            val top = ((p shr shift) and 0xFF) * (256 - fx) + ((q shr shift) and 0xFF) * fx
            val bottom = ((r shr shift) and 0xFF) * (256 - fx) + ((s shr shift) and 0xFF) * fx
            return (top * (256 - fy) + bottom * fy + 0x8000) shr 16
        }
        return (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    fun gray(): GrayImage = GrayImage(
        IntArray(px.size) { i ->
            val c = px[i]
            (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114 + 500) / 1000
        },
        w, h,
    )

    /**
     * Channel-first floats in BGR order (how these models were trained), normalised as
     * (v / 255 - mean) / std. Columns past the image up to [padW] stay 0.
     */
    fun toTensor(mean: FloatArray, std: FloatArray, padW: Int = w): FloatArray {
        val plane = h * padW
        val out = FloatArray(3 * plane)
        for (y in 0 until h) for (x in 0 until w) {
            val c = px[y * w + x]
            val o = y * padW + x
            for (ch in 0..2) out[ch * plane + o] = (((c shr (8 * ch)) and 0xFF) / 255f - mean[ch]) / std[ch]
        }
        return out
    }
}

/** Brightness 0..255 per pixel. */
class GrayImage(val px: IntArray, val w: Int, val h: Int) {

    fun resized(nw: Int, nh: Int): GrayImage {
        val out = IntArray(nw * nh)
        val sx = w.toFloat() / nw
        val sy = h.toFloat() / nh
        for (y in 0 until nh) {
            val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (h - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, h - 1)
            val ty = fy - y0
            for (x in 0 until nw) {
                val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (w - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, w - 1)
                val tx = fx - x0
                val top = px[y0 * w + x0] * (1 - tx) + px[y0 * w + x1] * tx
                val bottom = px[y1 * w + x0] * (1 - tx) + px[y1 * w + x1] * tx
                out[y * nw + x] = (top * (1 - ty) + bottom * ty + 0.5f).toInt()
            }
        }
        return GrayImage(out, nw, nh)
    }

    /** Median over a [k] x [k] window ([k] odd). */
    fun median(k: Int): GrayImage {
        val r = k / 2
        val half = k * k / 2 + 1
        val out = IntArray(px.size)
        val hist = IntArray(256)
        for (y in 0 until h) {
            hist.fill(0)
            fun column(x: Int, by: Int) {
                val cx = x.coerceIn(0, w - 1)
                for (dy in -r..r) hist[px[(y + dy).coerceIn(0, h - 1) * w + cx]] += by
            }
            for (x in -r..r) column(x, 1)
            for (x in 0 until w) {
                var acc = 0
                var v = -1
                while (acc < half) acc += hist[++v]
                out[y * w + x] = v
                column(x - r, -1)
                column(x + r + 1, 1)
            }
        }
        return GrayImage(out, w, h)
    }

    /** Brightest value over a [k] x [k] window: wipes thin dark strokes off a light page. */
    fun brightest(k: Int): GrayImage {
        val lo = -(k / 2)
        val hi = lo + k - 1
        val rows = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0
            for (d in max(0, x + lo)..min(w - 1, x + hi)) m = max(m, px[y * w + d])
            rows[y * w + x] = m
        }
        val out = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0
            for (d in max(0, y + lo)..min(h - 1, y + hi)) m = max(m, rows[d * w + x])
            out[y * w + x] = m
        }
        return GrayImage(out, w, h)
    }

    /** Wide blur, done on a quarter-size copy: only used to estimate the paper behind the ink. */
    fun blurred(sigma: Float): GrayImage {
        val small = resized(max(8, w / 4), max(8, h / 4))
        val s = max(0.5f, sigma / 4)
        val r = (3 * s).toInt().coerceAtLeast(1)
        val kernel = FloatArray(2 * r + 1) { exp(-((it - r) * (it - r)) / (2 * s * s)) }
        val total = kernel.sum()
        fun pass(src: IntArray, horizontal: Boolean): IntArray = IntArray(src.size) { i ->
            val x = i % small.w
            val y = i / small.w
            var sum = 0f
            for (d in -r..r) {
                val j = if (horizontal) y * small.w + (x + d).coerceIn(0, small.w - 1) else (y + d).coerceIn(0, small.h - 1) * small.w + x
                sum += kernel[d + r] * src[j]
            }
            (sum / total + 0.5f).toInt()
        }
        return GrayImage(pass(pass(small.px, true), false), small.w, small.h).resized(w, h)
    }

    /** Pixels clearly darker than the paper [background]. */
    fun inkAgainst(background: GrayImage): BooleanArray {
        val d = IntArray(px.size) { max(0, background.px[it] - px[it]) }
        val t = max(otsu(d), MIN_INK_CONTRAST)
        return BooleanArray(d.size) { d[it] > t }
    }

    private companion object {
        const val MIN_INK_CONTRAST = 18
    }
}

/** The threshold that best splits [values] (0..255) into two groups. */
internal fun otsu(values: IntArray): Int {
    val hist = IntArray(256)
    for (v in values) hist[v]++
    val total = values.size.toDouble()
    val mean = hist.indices.sumOf { it * hist[it].toDouble() } / total
    var below = 0.0
    var belowSum = 0.0
    var best = 0
    var bestSpread = 0.0
    for (t in 0..255) {
        below += hist[t] / total
        belowSum += t * hist[t] / total
        if (below <= 0.0 || below >= 1.0) continue
        val spread = (mean * below - belowSum).let { it * it } / (below * (1 - below))
        if (spread > bestSpread) {
            bestSpread = spread
            best = t
        }
    }
    return best
}

/**
 * Splits a line at blank gaps wider than [gap] times its height. The handwriting model never writes a
 * space, so the spaces in the text come from these gaps. Returns column ranges, end exclusive.
 */
internal fun wordSpans(line: GrayImage, gap: Float = WORD_GAP): List<IntRange> {
    val w = line.w
    val h = line.h
    val small = line.resized(max(8, w / 4), max(8, h / 4))
    val k = if (min(h, w) > 12) min(51, (min(h, w) / 4) or 1) else 3
    val ink = line.inkAgainst(small.median(k).resized(w, h))
    val top = (h * 0.12f).toInt()
    val bottom = (h * 0.88f).toInt()
    val enough = max(1f, h * 0.015f)
    val xs = (0 until w).filter { x -> (top until bottom).count { ink[it * w + x] } > enough }
    if (xs.isEmpty()) return listOf(0 until w)
    val edge = (0.1f * h).toInt()
    val out = ArrayList<IntRange>()
    var start = max(0, xs[0] - edge)
    for (i in 1 until xs.size) {
        val a = xs[i - 1]
        val b = xs[i]
        if (b - a <= gap * h) continue
        val margin = min(0.12f * h, (b - a) / 2f).toInt()
        out += start until a + margin
        start = b - margin
    }
    out += start until min(w, xs.last() + edge)
    return out.filter { it.last + 1 - it.first > 4 }
}

private const val WORD_GAP = 0.3f

/**
 * Where the text starts after a hand-drawn checkbox at the front of the line, or null when there is none.
 * A checkbox is a lone, small, nearly square outline with a clear gap behind it. A letter such as ㅁ can look
 * the same, so the reader only trusts this when a page has several.
 */
internal fun checkboxEnd(line: GrayImage): Int? {
    val w = line.w
    val h = line.h
    if (h < 12) return null
    val paper = line.brightest(max(3, h / 5)).blurred(h / 4f)
    val shapes = shapes(closed(line.inkAgainst(paper), w, h), w, h)
        .filter { max(it.w, it.h) > 0.1f * h }
        .sortedWith(compareBy<Shape> { it.x }.thenBy { it.y })
    if (shapes.size < 2) return null
    val box = shapes[0]
    val ratio = box.w.toFloat() / box.h
    if (box.x >= 0.5f * h || box.h <= 0.18f * h || box.h >= 0.55f * h || ratio <= 0.55f || ratio >= 1.5f) return null
    if (box.holeArea < 0.12f * box.w * box.h || box.outlineArea < 0.73f * box.rectArea) return null
    val end = box.x + box.w
    if (shapes[1].x - end < 0.17f * h) return null
    return end + (0.06f * h).toInt()
}

/** 3x3 closing: joins strokes that nearly touch. */
private fun closed(mask: BooleanArray, w: Int, h: Int): BooleanArray {
    fun pass(src: BooleanArray, grow: Boolean) = BooleanArray(src.size) { i ->
        val x = i % w
        val y = i / w
        var hit = false
        for (dy in -1..1) for (dx in -1..1) {
            val nx = x + dx
            val ny = y + dy
            if (nx in 0 until w && ny in 0 until h && src[ny * w + nx] == grow) hit = true
        }
        if (grow) hit else !hit
    }
    return pass(pass(mask, true), false)
}

/** One connected stroke: its bounding box, the area inside its outline, its largest hole, its tightest rotated box. */
private class Shape(val x: Int, val y: Int, val w: Int, val h: Int, val outlineArea: Float, val holeArea: Float, val rectArea: Float)

private fun shapes(mask: BooleanArray, w: Int, h: Int): List<Shape> {
    val seen = BooleanArray(mask.size)
    val stack = IntArray(mask.size)
    val out = ArrayList<Shape>()
    for (start in mask.indices) {
        if (!mask[start] || seen[start]) continue
        var sp = 0
        var x0 = w
        var x1 = -1
        var y0 = h
        var y1 = -1
        val pixels = ArrayList<Int>()
        stack[sp++] = start
        seen[start] = true
        while (sp > 0) {
            val p = stack[--sp]
            pixels += p
            val x = p % w
            val y = p / w
            x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
            for (ny in max(0, y - 1)..min(h - 1, y + 1)) for (nx in max(0, x - 1)..min(w - 1, x + 1)) {
                val q = ny * w + nx
                if (mask[q] && !seen[q]) {
                    seen[q] = true
                    stack[sp++] = q
                }
            }
        }
        // Only the front of the line matters: a checkbox and what follows it.
        if (max(x1 - x0, y1 - y0) + 1 <= 0.1f * h) continue
        out += measure(pixels, w, x0, y0, x1, y1)
    }
    return out
}

private fun measure(pixels: List<Int>, w: Int, x0: Int, y0: Int, x1: Int, y1: Int): Shape {
    // A copy with a one-pixel margin, so everything outside the outline is connected.
    val lw = x1 - x0 + 3
    val lh = y1 - y0 + 3
    val kind = IntArray(lw * lh) // 0 unknown, 1 stroke, 2 outside, 3 and up: holes
    for (p in pixels) kind[(p / w - y0 + 1) * lw + (p % w - x0 + 1)] = 1
    val stack = IntArray(lw * lh)
    fun fill(start: Int, label: Int): Int {
        var sp = 0
        var n = 0
        stack[sp++] = start
        kind[start] = label
        while (sp > 0) {
            val p = stack[--sp]
            n++
            val x = p % lw
            fun visit(q: Int) {
                if (kind[q] == 0) {
                    kind[q] = label
                    stack[sp++] = q
                }
            }
            if (x > 0) visit(p - 1)
            if (x < lw - 1) visit(p + 1)
            if (p >= lw) visit(p - lw)
            if (p < lw * (lh - 1)) visit(p + lw)
        }
        return n
    }
    fill(0, 2)
    /** Stroke pixels that touch the region [label] on a side. */
    fun rim(label: Int) = kind.indices.count { p ->
        kind[p] == 1 && (kind[p - 1] == label || kind[p + 1] == label || kind[p - lw] == label || kind[p + lw] == label)
    }
    var filled = pixels.size
    var hole = 0f
    var label = 3
    for (p in kind.indices) {
        if (kind[p] != 0) continue
        val n = fill(p, label)
        filled += n
        // Areas are measured along the middle of the stroke's edge pixels (Pick's theorem).
        hole = max(hole, n + rim(label) / 2f - 1)
        label++
    }
    val outline = filled - rim(2) / 2f - 1
    val hull = DbPostProcess.convexHull(pixels.map { Pt((it % w).toFloat(), (it / w).toFloat()) })
    val rect = DbPostProcess.minAreaRect(hull)
    val rectArea = if (rect == null) 0f else abs((rect.w - 1) * (rect.h - 1))
    return Shape(x0, y0, x1 - x0 + 1, y1 - y0 + 1, outline, hole, rectArea)
}
