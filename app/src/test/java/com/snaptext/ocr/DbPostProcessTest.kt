package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DbPostProcessTest {

    private fun blank(w: Int, h: Int) = FloatArray(w * h)

    private fun fillRect(p: FloatArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, v: Float = 0.9f) {
        for (y in y0 until y1) for (x in x0 until x1) p[y * w + x] = v
    }

    @Test
    fun findsTwoHorizontalLinesInReadingOrder() {
        val w = 200; val h = 100
        val p = blank(w, h)
        fillRect(p, w, 20, 20, 180, 30)
        fillRect(p, w, 20, 60, 120, 70)
        val boxes = sortBoxes(DbPostProcess().boxes(p, w, h))
        assertEquals(2, boxes.size)
        val top = boxes[0]
        assertTrue("top line first", top.centerY < boxes[1].centerY)
        // 160x10 region grown by unclip (d = 1600*1.6/340 ≈ 7.5 each side)
        assertTrue("width ${top.width}", top.width in 170f..180f)
        assertTrue("height ${top.height}", top.height in 22f..30f)
        // Corners: TL is left of TR and above BL
        val c = top.corners
        assertTrue(c[0].x < c[1].x && c[0].y < c[3].y)
    }

    @Test
    fun dropsLowScoreRegions() {
        val w = 100; val h = 50
        val p = blank(w, h)
        fillRect(p, w, 10, 10, 90, 20, v = 0.4f) // above thresh 0.3, below box_thresh 0.5
        assertEquals(0, DbPostProcess().boxes(p, w, h).size)
    }

    @Test
    fun rotatedRectIsDetectedWithItsAngle() {
        val w = 300; val h = 300
        val p = blank(w, h)
        val ang = 20.0 * PI / 180
        // Paint a 150x16 bar rotated 20 degrees around (150,150)
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x - 150.0; val dy = y - 150.0
            val u = dx * cos(ang) + dy * sin(ang)
            val v = -dx * sin(ang) + dy * cos(ang)
            if (abs(u) < 75 && abs(v) < 8) p[y * w + x] = 0.9f
        }
        val boxes = DbPostProcess().boxes(p, w, h)
        assertEquals(1, boxes.size)
        val c = boxes[0].corners
        val measured = Math.toDegrees(kotlin.math.atan2((c[1].y - c[0].y).toDouble(), (c[1].x - c[0].x).toDouble()))
        assertEquals(20.0, measured, 2.0)
        assertTrue(boxes[0].width > boxes[0].height * 4)
    }

    @Test
    fun ctcCollapsesRepeatsAndBlanks() {
        val chars = listOf("", "가", "나", " ")
        // steps: 가 가 blank 가 나
        val seq = intArrayOf(1, 1, 0, 1, 2)
        val logits = FloatArray(seq.size * 4)
        seq.forEachIndexed { t, c -> logits[t * 4 + c] = 0.9f }
        assertEquals("가가나", ctcDecode(logits, 0, seq.size, 4, chars).first)
    }

    @Test
    fun joinLinesGroupsBySameRow() {
        fun box(x: Float, y: Float) = TextBox(listOf(Pt(x, y), Pt(x + 50, y), Pt(x + 50, y + 20), Pt(x, y + 20)), 1f)
        val text = joinLines(listOf(box(100f, 0f) to "world", box(0f, 2f) to "hello", box(0f, 40f) to "next"))
        assertEquals("hello world\nnext", text)
    }

    @Test
    fun mergeParagraphsJoinsWrappedLinesOnly() {
        fun box(x: Float, y: Float, w: Float) = TextBox(listOf(Pt(x, y), Pt(x + w, y), Pt(x + w, y + 20), Pt(x, y + 20)), 1f)
        val items = listOf(
            box(0f, 0f, 400f) to "첫 줄이 오른쪽 끝까지",
            box(0f, 26f, 150f) to "이어지는 줄",
            box(0f, 52f, 120f) to "짧은 줄",
            box(0f, 78f, 120f) to "다음 항목",
        )
        assertEquals("첫 줄이 오른쪽 끝까지 이어지는 줄\n짧은 줄\n다음 항목", joinLines(items, mergeParagraphs = true))
        assertEquals(4, joinLines(items).lines().size)
    }
}
