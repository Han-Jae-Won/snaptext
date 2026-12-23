package com.snaptext.ocr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The four corners of a page in image pixels: top-left, top-right, bottom-right, bottom-left. */
data class PageQuad(val corners: List<Pt>) {
    fun scaled(f: Float) = PageQuad(corners.map { Pt(it.x * f, it.y * f) })

    /**
     * Width / height of the real sheet. A tilted sheet looks shorter than it is, so its side lengths in the
     * photo alone would stretch the letters. Uses the vanishing points (Zhang & He, "Whiteboard scanning"),
     * with the lens looking at the centre of the [imageW] x [imageH] photo.
     */
    fun aspect(imageW: Int, imageH: Int): Float {
        val (tl, tr, br, bl) = corners
        val bySides = max(dist(tl, tr), dist(bl, br)) / max(dist(tl, bl), dist(tr, br))
        val unit = max(imageW, imageH).toDouble()
        fun ray(p: Pt) = doubleArrayOf((p.x - imageW / 2.0) / unit, (p.y - imageH / 2.0) / unit, 1.0)
        fun triple(a: DoubleArray, b: DoubleArray, c: DoubleArray) =
            (a[1] * b[2] - a[2] * b[1]) * c[0] + (a[2] * b[0] - a[0] * b[2]) * c[1] + (a[0] * b[1] - a[1] * b[0]) * c[2]
        val m1 = ray(tl)
        val m2 = ray(tr)
        val m3 = ray(bl)
        val m4 = ray(br)
        val k2 = triple(m1, m4, m3) / triple(m2, m4, m3)
        val k3 = triple(m1, m4, m2) / triple(m3, m4, m2)
        val across = DoubleArray(3) { k2 * m2[it] - m1[it] }
        val down = DoubleArray(3) { k3 * m3[it] - m1[it] }
        // Focal length in photo lengths: from the photo when the tilt shows it, else a phone's main lens.
        val measured = -(across[0] * down[0] + across[1] * down[1]) / (across[2] * down[2])
        val tiltedBothWays = abs(across[2]) > 0.05 && abs(down[2]) > 0.05
        val f2 = if (tiltedBothWays && measured in 0.25..9.0) measured else PHONE_FOCAL * PHONE_FOCAL
        fun length(v: DoubleArray) = sqrt((v[0] * v[0] + v[1] * v[1]) / f2 + v[2] * v[2])
        val ratio = (length(across) / length(down)).toFloat()
        // Off by much more than a tilt explains (or not a number): trust the sides.
        return if (ratio / bySides in 0.6f..1.7f) ratio else bySides
    }

    /** Whether [p] is inside, or at most [margin] pixels outside. */
    fun contains(p: Pt, margin: Float = 0f): Boolean = corners.indices.all { i ->
        val a = corners[i]
        val b = corners[(i + 1) % 4]
        // Corners run clockwise on screen, so the inside is on the right of every side.
        ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) / max(1e-3f, dist(a, b)) >= -margin
    }
}

/** Focal length of a typical phone main camera, as a share of the photo's long side. */
private const val PHONE_FOCAL = 0.7

/**
 * Finds a sheet of paper in a photo without any native library.
 *
 * Works on a small brightness image (long side about [SIDE]):
 * 1. thin dark marks (text, table lines) are erased, so what remains is mostly the page and its background;
 * 2. a Hough vote finds long straight edges, keeping track of which side is brighter;
 * 3. every pair of left/right and top/bottom edges makes a candidate, scored by how much of its
 *    outline really is an edge with the bright side inside, and by its size.
 *
 * It would rather find nothing than cut a photo in the wrong place: the page must be brighter than
 * what surrounds it, on all four sides.
 */
object PageDetector {
    /** Long side of the brightness image [find] is meant for. */
    const val SIDE = 320

    /** One long edge: x*cos + y*sin = rho, with the bright side towards +(cos, sin). */
    private class Line(val cos: Float, val sin: Float, val rho: Float)

    fun find(lum: IntArray, w: Int, h: Int): PageQuad? {
        if (w < 40 || h < 40) return null
        val g = blur(eraseThinMarks(lum, w, h), w, h)

        // Sobel gradient; it points to the brighter side.
        val gx = FloatArray(w * h)
        val gy = FloatArray(w * h)
        val mag = FloatArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val dx = (g[i - w + 1] + 2 * g[i + 1] + g[i + w + 1] - g[i - w - 1] - 2 * g[i - 1] - g[i + w - 1]) / 8f
            val dy = (g[i + w - 1] + 2 * g[i + w] + g[i + w + 1] - g[i - w - 1] - 2 * g[i - w] - g[i - w + 1]) / 8f
            gx[i] = dx
            gy[i] = dy
            mag[i] = sqrt(dx * dx + dy * dy)
        }

        val lines = houghLines(gx, gy, mag, w, h)
        // The side of the page a line can be, from where its bright side is.
        val left = lines.filter { it.cos > SIDE_COS }
        val right = lines.filter { it.cos < -SIDE_COS }
        val top = lines.filter { it.sin > SIDE_COS }
        val bottom = lines.filter { it.sin < -SIDE_COS }

        var best: List<Pt>? = null
        var bestScore = 0f
        for (l in left) for (r in right) for (t in top) for (b in bottom) {
            val q = listOf(
                cross(l, t) ?: continue,
                cross(r, t) ?: continue,
                cross(r, b) ?: continue,
                cross(l, b) ?: continue,
            )
            if (!plausible(q, w, h)) continue
            val area = area(q) / (w * h)
            // Even with a perfect outline it could not win: skip the slow part.
            if (sqrt(area) <= bestScore) continue
            var sum = 0f
            var weakest = 1f
            for (i in 0..3) {
                val s = support(q[i], q[(i + 1) % 4], gx, gy, mag, w, h)
                sum += s
                weakest = min(weakest, s)
                if (s < MIN_SUPPORT) break
            }
            if (weakest < MIN_SUPPORT) continue
            val outline = sum / 4f
            val score = outline * outline * sqrt(area)
            if (score > bestScore && brighterInside(q, g, w, h)) {
                bestScore = score
                best = q
            }
        }
        val found = best ?: return null
        val refined = refine(found, gx, gy, mag, w, h)
        return PageQuad(if (plausible(refined, w, h)) refined else found)
    }

    /** Grey closing: strokes thinner than the window take the colour of the paper around them. */
    private fun eraseThinMarks(lum: IntArray, w: Int, h: Int): IntArray {
        fun pass(src: IntArray, horizontal: Boolean, takeMax: Boolean): IntArray {
            val out = IntArray(src.size)
            for (y in 0 until h) for (x in 0 until w) {
                var v = src[y * w + x]
                for (d in -CLOSE_RADIUS..CLOSE_RADIUS) {
                    val o = if (horizontal) {
                        y * w + (x + d).coerceIn(0, w - 1)
                    } else {
                        (y + d).coerceIn(0, h - 1) * w + x
                    }
                    v = if (takeMax) max(v, src[o]) else min(v, src[o])
                }
                out[y * w + x] = v
            }
            return out
        }
        val grown = pass(pass(lum, horizontal = true, takeMax = true), horizontal = false, takeMax = true)
        return pass(pass(grown, horizontal = true, takeMax = false), horizontal = false, takeMax = false)
    }

    /** 3x3 box blur. */
    private fun blur(src: IntArray, w: Int, h: Int): IntArray {
        val out = src.copyOf()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            out[i] = (
                src[i - w - 1] + src[i - w] + src[i - w + 1] + src[i - 1] + src[i] + src[i + 1] +
                    src[i + w - 1] + src[i + w] + src[i + w + 1]
                ) / 9
        }
        return out
    }

    /**
     * The strongest straight edges, up to [LINES_PER_SIDE] for each of the four directions. The pixels of
     * a line stop voting once it is taken, so one long edge can't fill the list with near-copies of itself.
     */
    private fun houghLines(gx: FloatArray, gy: FloatArray, mag: FloatArray, w: Int, h: Int): List<Line> {
        val diag = sqrt((w * w + h * h).toFloat()).toInt() + 1
        val rhos = 2 * diag + 1
        val cosT = FloatArray(ANGLES) { cos(it * 2 * PI / ANGLES).toFloat() }
        val sinT = FloatArray(ANGLES) { sin(it * 2 * PI / ANGLES).toFloat() }
        val votes = FloatArray(ANGLES * rhos)

        class Edge(val x: Int, val y: Int, val angle: Int, val vote: Float)
        fun cast(e: Edge, vote: Float) {
            for (d in -ANGLE_SPREAD..ANGLE_SPREAD) {
                val t = Math.floorMod(e.angle + d, ANGLES)
                votes[t * rhos + (e.x * cosT[t] + e.y * sinT[t]).roundToInt() + diag] += vote
            }
        }

        // Edge pixels by direction: 0 = bright side to the right, 1 = below, 2 = left, 3 = above.
        val edges = List(4) { ArrayList<Edge>() }
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val m = mag[i]
            if (m < MIN_GRADIENT) continue
            // Only local peaks across the edge vote, so a soft edge counts once.
            val nx = gx[i] / m
            val ny = gy[i] / m
            val across = ny.roundToInt() * w + nx.roundToInt()
            if (mag[i + across] > m || mag[i - across] > m) continue
            val angle = Math.floorMod((atan2(ny, nx) / (2 * PI) * ANGLES).roundToInt(), ANGLES)
            // A faint edge as straight as a strong one still counts for a good part.
            val e = Edge(x, y, angle, 0.4f + 0.6f * min(1f, m / STRONG_GRADIENT))
            edges[Math.floorMod(angle + ANGLES / 8, ANGLES) / (ANGLES / 4)] += e
            cast(e, e.vote)
        }

        val minVotes = min(w, h) * 0.1f
        val picked = ArrayList<Line>()
        for (dir in 0..3) {
            var left: List<Edge> = edges[dir]
            repeat(LINES_PER_SIDE) {
                var top = minVotes
                var best = -1
                for (dt in -ANGLES / 8 until ANGLES / 8) {
                    val t = Math.floorMod(dir * ANGLES / 4 + dt, ANGLES)
                    for (i in t * rhos until (t + 1) * rhos) {
                        if (votes[i] > top) {
                            top = votes[i]
                            best = i
                        }
                    }
                }
                if (best < 0) return@repeat
                val t = best / rhos
                val line = Line(cosT[t], sinT[t], (best % rhos - diag).toFloat())
                picked += line
                val (gone, rest) = left.partition { abs(it.x * line.cos + it.y * line.sin - line.rho) <= 2f }
                gone.forEach { cast(it, -it.vote) }
                left = rest
                votes[best] = 0f
            }
        }
        return picked
    }

    private fun cross(a: Line, b: Line): Pt? {
        val det = a.cos * b.sin - b.cos * a.sin
        if (abs(det) < 0.3f) return null
        return Pt((a.rho * b.sin - b.rho * a.sin) / det, (a.cos * b.rho - b.cos * a.rho) / det)
    }

    /** A page-like shape: big enough, in the frame, with corners and side lengths a tilted sheet can have. */
    private fun plausible(q: List<Pt>, w: Int, h: Int): Boolean {
        val mx = w * 0.02f
        val my = h * 0.02f
        if (q.any { it.x < -mx || it.x > w - 1 + mx || it.y < -my || it.y > h - 1 + my }) return false
        for (i in 0..3) {
            val p = q[i]
            val a = q[(i + 3) % 4]
            val b = q[(i + 1) % 4]
            val la = dist(p, a)
            val lb = dist(p, b)
            if (la < 20f || lb < 20f) return false
            // Turning the wrong way means crossed or dented sides.
            val turn = ((p.x - a.x) * (b.y - p.y) - (p.y - a.y) * (b.x - p.x)) / (la * lb)
            if (turn < MIN_CORNER_SINE) return false
        }
        val ratioH = dist(q[0], q[1]) / dist(q[3], q[2])
        val ratioV = dist(q[0], q[3]) / dist(q[1], q[2])
        if (ratioH !in 0.5f..2f || ratioV !in 0.5f..2f) return false
        return area(q) >= MIN_AREA * w * h
    }

    private fun area(q: List<Pt>): Float {
        var s = 0f
        for (i in 0..3) {
            val a = q[i]
            val b = q[(i + 1) % 4]
            s += a.x * b.y - b.x * a.y
        }
        return s / 2f
    }

    /** Calls [use] along the side a-b with the best edge pixel near each step (or -1) and its offset inwards. */
    private inline fun walkSide(
        a: Pt, b: Pt, reach: Int, gx: FloatArray, gy: FloatArray, mag: FloatArray, w: Int, h: Int,
        use: (x: Float, y: Float, found: Boolean) -> Unit,
    ) {
        val len = dist(a, b)
        val ux = (b.x - a.x) / len
        val uy = (b.y - a.y) / len
        // Inward normal of a clockwise outline.
        val nx = -uy
        val ny = ux
        val steps = (len / 2f).toInt().coerceAtLeast(8)
        for (k in 1 until steps) {
            val px = a.x + (b.x - a.x) * k / steps
            val py = a.y + (b.y - a.y) * k / steps
            var bestM = MIN_GRADIENT
            var bx = 0f
            var by = 0f
            var found = false
            for (d in -reach..reach) {
                val x = px + nx * d
                val y = py + ny * d
                val xi = x.roundToInt()
                val yi = y.roundToInt()
                if (xi !in 1 until w - 1 || yi !in 1 until h - 1) continue
                val i = yi * w + xi
                val m = mag[i]
                if (m > bestM && gx[i] * nx + gy[i] * ny > 0.85f * m) {
                    bestM = m
                    // Step along the normal only, so rounding to whole pixels doesn't bend the line.
                    bx = x
                    by = y
                    found = true
                }
            }
            use(bx, by, found)
        }
    }

    /** Share of the side a-b that lies on an edge with its bright side inwards. */
    private fun support(a: Pt, b: Pt, gx: FloatArray, gy: FloatArray, mag: FloatArray, w: Int, h: Int): Float {
        var hit = 0
        var n = 0
        walkSide(a, b, 2, gx, gy, mag, w, h) { _, _, found ->
            n++
            if (found) hit++
        }
        return if (n == 0) 0f else hit.toFloat() / n
    }

    /** Along each side, the strip just inside must be clearly brighter than the strip just outside. */
    private fun brighterInside(q: List<Pt>, g: IntArray, w: Int, h: Int): Boolean {
        for (i in 0..3) {
            val a = q[i]
            val b = q[(i + 1) % 4]
            val len = dist(a, b)
            val nx = -(b.y - a.y) / len
            val ny = (b.x - a.x) / len
            var diff = 0f
            var n = 0
            for (k in 1..19) {
                val px = a.x + (b.x - a.x) * k / 20f
                val py = a.y + (b.y - a.y) * k / 20f
                val xi = (px + nx * STRIP).roundToInt()
                val yi = (py + ny * STRIP).roundToInt()
                val xo = (px - nx * STRIP).roundToInt()
                val yo = (py - ny * STRIP).roundToInt()
                if (xi !in 0 until w || yi !in 0 until h || xo !in 0 until w || yo !in 0 until h) continue
                diff += g[yi * w + xi] - g[yo * w + xo]
                n++
            }
            if (n < 8 || diff / n < MIN_CONTRAST) return false
        }
        return true
    }

    /** Fits each side to the edge pixels along it (the Hough grid is only about a pixel and a degree fine). */
    private fun refine(q: List<Pt>, gx: FloatArray, gy: FloatArray, mag: FloatArray, w: Int, h: Int): List<Pt> {
        val sides = (0..3).map { i ->
            val a = q[i]
            val b = q[(i + 1) % 4]
            var n = 0
            var sx = 0.0
            var sy = 0.0
            var sxx = 0.0
            var syy = 0.0
            var sxy = 0.0
            walkSide(a, b, 3, gx, gy, mag, w, h) { x, y, found ->
                if (found) {
                    n++
                    sx += x
                    sy += y
                    sxx += x * x
                    syy += y * y
                    sxy += x * y
                }
            }
            if (n < 8) return q
            val mx = sx / n
            val my = sy / n
            // Direction of least spread is the line's normal.
            val theta = 0.5 * atan2(2 * (sxy / n - mx * my), (sxx / n - mx * mx) - (syy / n - my * my)) + PI / 2
            Line(cos(theta).toFloat(), sin(theta).toFloat(), (mx * cos(theta) + my * sin(theta)).toFloat())
        }
        // Sides are top, right, bottom, left; corner i is where side i-1 meets side i.
        return (0..3).map { i ->
            val p = cross(sides[(i + 3) % 4], sides[i]) ?: return q
            if (dist(p, q[i]) > 8f) return q
            p
        }
    }

    private const val CLOSE_RADIUS = 3
    private const val ANGLES = 240
    /** Votes also go to directions up to 6 degrees from the measured one. */
    private const val ANGLE_SPREAD = 4
    private const val LINES_PER_SIDE = 8
    private const val SIDE_COS = 0.7f
    private const val MIN_GRADIENT = 1.5f
    private const val STRONG_GRADIENT = 20f
    private const val MIN_SUPPORT = 0.6f
    private const val MIN_AREA = 0.08f
    /** Corners between about 50 and 130 degrees. */
    private const val MIN_CORNER_SINE = 0.77f
    private const val STRIP = 6f
    private const val MIN_CONTRAST = 5f
}
