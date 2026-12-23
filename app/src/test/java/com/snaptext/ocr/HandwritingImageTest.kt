package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingImageTest {
    private val paper = 230
    private val ink = 40

    private fun page(w: Int, h: Int, paint: (Int, Int) -> Boolean) =
        GrayImage(IntArray(w * h) { if (paint(it % w, it / w)) ink else paper }, w, h)

    private fun bar(x: Int, y: Int, xs: IntRange, ys: IntRange) = x in xs && y in ys

    @Test
    fun splitsWordsAtWideGapsOnly() {
        // Height 60: a 10px gap stays inside a word, a 40px gap ends it.
        val line = page(300, 60) { x, y -> bar(x, y, 20..60, 15..45) || bar(x, y, 71..110, 15..45) || bar(x, y, 151..250, 15..45) }
        val spans = wordSpans(line)
        assertEquals(2, spans.size)
        assertTrue(spans[0].first <= 20 && spans[0].last in 110..130)
        assertTrue(spans[1].first in 130..151 && spans[1].last >= 250)
    }

    @Test
    fun blankLineStaysWhole() {
        assertEquals(listOf(0 until 200), wordSpans(page(200, 50) { _, _ -> false }))
    }

    /** A square outline at the front of a 60px line, then writing from [textFrom] on. */
    private fun boxed(textFrom: Int, open: Boolean = false) = page(300, 60) { x, y ->
        val outer = x in 8..30 && y in 19..41
        val inner = x in 11..27 && y in 22..38
        (outer && !inner && !(open && x > 27)) || bar(x, y, textFrom..textFrom + 30, 12..48) || bar(x, y, textFrom + 40..260, 12..48)
    }

    @Test
    fun findsACheckboxBeforeTheText() {
        val end = checkboxEnd(boxed(textFrom = 60))
        assertNotNull(end)
        assertTrue("$end", end!! in 31..45)
    }

    @Test
    fun aSquareTightAgainstTheTextIsALetter() = assertNull(checkboxEnd(boxed(textFrom = 36)))

    @Test
    fun anOpenShapeIsNotACheckbox() = assertNull(checkboxEnd(boxed(textFrom = 60, open = true)))

    @Test
    fun cutsAQuarterTurnedBoxUpright() {
        // Red, green, blue from top to bottom; read downwards they must come out left to right.
        val colours = intArrayOf(0xFF0000, 0x00FF00, 0x0000FF)
        val image = RgbImage(IntArray(10 * 30) { colours[it / 10 / 10] }, 10, 30)
        val box = TextBox(listOf(Pt(0f, 0f), Pt(10f, 0f), Pt(10f, 30f), Pt(0f, 30f)), 1f)
        val cut = image.cut(box.turned(1))
        assertEquals(30, cut.w)
        assertEquals(10, cut.h)
        assertEquals(colours.toList(), listOf(4, 14, 24).map { cut.px[5 * cut.w + it] })
        assertEquals(colours.reversed(), listOf(5, 15, 25).map { image.cut(box.turned(3)).px[5 * 30 + it] })
    }

    @Test
    fun tensorIsBlueFirstAndPaddedWithZeros() {
        val t = RgbImage(intArrayOf(0x3366FF), 1, 1).toTensor(FloatArray(3), FloatArray(3) { 1f }, padW = 2)
        assertEquals(listOf(1f, 0f, 0.4f, 0f, 0.2f, 0f), t.toList())
    }

    @Test
    fun ctcCollapsesRepeatsAndBlanks() {
        val chars = listOf("", "가", "나", " ")
        val seq = intArrayOf(1, 1, 0, 1, 2)
        val scores = FloatArray(seq.size * 4)
        seq.forEachIndexed { t, c -> scores[t * 4 + c] = 0.9f }
        val (text, sure) = ctcDecode(scores, seq.size, 4, chars)
        assertEquals("가가나", text)
        assertEquals(0.9f, sure, 0.001f)
    }
}
