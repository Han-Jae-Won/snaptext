package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class PageDetectorTest {
    private val w = 240
    private val h = 320
    private val tilted = PageQuad(listOf(Pt(50f, 40f), Pt(190f, 55f), Pt(205f, 270f), Pt(30f, 255f)))

    /** Desk, page and lines of "text", with a little noise. */
    private fun scene(page: PageQuad?, desk: Int, paper: Int): IntArray {
        val rnd = Random(1)
        return IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val on = page != null && page.contains(Pt(x.toFloat(), y.toFloat()))
            val ink = on && page!!.contains(Pt(x.toFloat(), y.toFloat()), -12f) && y % 9 < 2 && x % 7 != 0
            (if (ink) 40 else if (on) paper else desk) + rnd.nextInt(-3, 4)
        }
    }

    private fun assertNear(expected: PageQuad, found: PageQuad?) {
        assertNotNull("no page found", found)
        expected.corners.zip(found!!.corners).forEachIndexed { i, (e, f) ->
            assertTrue("corner $i: expected $e, found $f", dist(e, f) < 3f)
        }
    }

    @Test
    fun findsTiltedPageOnDarkDesk() = assertNear(tilted, PageDetector.find(scene(tilted, 60, 230), w, h))

    @Test
    fun findsPageOnLightDesk() = assertNear(tilted, PageDetector.find(scene(tilted, 205, 235), w, h))

    @Test
    fun leavesPhotoAloneWithoutPage() {
        assertNull(PageDetector.find(scene(null, 120, 0), w, h))
        // The paper fills the whole frame.
        val all = PageQuad(listOf(Pt(-50f, -50f), Pt(300f, -50f), Pt(300f, 400f), Pt(-50f, 400f)))
        assertNull(PageDetector.find(scene(all, 0, 230), w, h))
    }

    @Test
    fun tableFrameOnPaperIsNotAPage() {
        val lum = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val onX = (x == 40 || x == 200) && y in 60..260
            val onY = (y == 60 || y == 260) && x in 40..200
            if (onX || onY) 30 else 235
        }
        assertNull(PageDetector.find(lum, w, h))
    }

    @Test
    fun pageRunningOutOfFrameIsLeftAlone() {
        val cut = PageQuad(listOf(Pt(50f, 40f), Pt(300f, 40f), Pt(300f, 280f), Pt(50f, 280f)))
        assertNull(PageDetector.find(scene(cut, 60, 230), w, h))
    }

    private fun line(x: Float, y: Float, width: Float, text: String) =
        OcrPiece(TextBox(listOf(Pt(x, y), Pt(x + width, y), Pt(x + width, y + 10), Pt(x, y + 10)), 0.9f), text)

    @Test
    fun keepsTextOnlyWhenItIsOnThePage() {
        val body = (0..9).map { line(70f, 70f + it * 15, 90f, "본문 글자 여러 개") }
        assertTrue(pageKeepsText(tilted, body, 3f))
        // A couple of stray letters beside the page don't matter.
        assertTrue(pageKeepsText(tilted, body + line(2f, 5f, 10f, "Q"), 3f))
        // A line cut by the outline, or a second text next to the page, does.
        assertFalse(pageKeepsText(tilted, body + line(150f, 100f, 80f, "잘린 줄"), 3f))
        assertFalse(pageKeepsText(tilted, body + line(5f, 290f, 200f, "페이지 밖에 있는 다른 글"), 3f))
        assertTrue(pageKeepsText(tilted, emptyList(), 3f))
    }

    @Test
    fun quadScalesAndContains() {
        assertEquals(100f, tilted.scaled(2f).corners[0].x, 0.01f)
        assertTrue(tilted.contains(Pt(120f, 150f)))
        assertFalse(tilted.contains(Pt(10f, 150f)))
    }

    /** An A4 sheet seen by a 3000x4000 phone camera, tilted by [ax] and [ay] and turned by [az] (radians). */
    private fun a4(ax: Double, ay: Double, az: Double): PageQuad = PageQuad(
        listOf(-105.0 to -148.5, 105.0 to -148.5, 105.0 to 148.5, -105.0 to 148.5).map { (x0, y0) ->
            val x1 = x0 * cos(az) - y0 * sin(az)
            val y1 = x0 * sin(az) + y0 * cos(az)
            val y2 = y1 * cos(ax)
            val z2 = y1 * sin(ax)
            val x3 = x1 * cos(ay) + z2 * sin(ay)
            val z3 = -x1 * sin(ay) + z2 * cos(ay) + 420.0
            Pt((1500 + 2800 * x3 / z3).toFloat(), (2000 + 2800 * y2 / z3).toFloat())
        },
    )

    @Test
    fun recoversA4ProportionsWhenTilted() {
        for ((ax, ay, az) in listOf(
            Triple(0.0, 0.0, 0.0), Triple(0.6, 0.0, 0.0), Triple(0.0, 0.5, 0.1), Triple(0.5, 0.4, 0.15), Triple(-0.7, 0.1, -0.1),
        )) {
            assertEquals("tilt $ax $ay $az", 210f / 297f, a4(ax, ay, az).aspect(3000, 4000), 0.03f)
        }
    }
}
