package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class InkTest {
    private val w = 600
    private val h = 300

    private fun rgb(r: Int, g: Int, b: Int) =
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** Paper that gets darker to the right, with grain; [ink] draws on top. */
    private fun page(from: Int = 230, to: Int = 130, ink: (Int, Int) -> Int?): IntArray {
        val random = Random(1)
        return IntArray(w * h) { i ->
            val x = i % w
            ink(x, i / w) ?: (from + (to - from) * x / w + random.nextInt(-4, 5)).let { rgb(it, it, it - 10) }
        }
    }

    private fun stroke(x: Int, y: Int) = x in 100..500 && y in 140..146 || x in 298..304 && y in 80..220

    @Test
    fun signatureIsLiftedOffShadowedPaper() {
        // Plus one speck of dust in the corner.
        val px = page { x, y -> if (stroke(x, y) || x in 20..21 && y in 20..21) rgb(30, 50, 140) else null }
        val cut = SignatureCut.of(px, w, h)
        assertNotNull(cut)
        cut!!
        // Trimmed to the strokes (401 x 141) with a small margin, so the dust is gone.
        assertTrue("${cut.w}x${cut.h}", cut.w in 401..440 && cut.h in 141..180)
        assertEquals(100 - (cut.w - 401) / 2, cut.left)
        assertEquals(0, cut.px[0] ushr 24)
        val middle = cut.px[(143 - cut.top) * cut.w + 200 - cut.left]
        assertEquals(255, middle ushr 24)
        assertTrue("stays blue", (middle and 0xFF) > ((middle shr 16) and 0xFF) + 60)
        val solid = cut.px.count { it ushr 24 > 128 }
        val drawn = (0 until w * h).count { stroke(it % w, it / w) }
        assertTrue("$solid of $drawn", solid in drawn * 95 / 100..drawn * 105 / 100)
    }

    @Test
    fun signatureInBlack() {
        val cut = SignatureCut.of(page { x, y -> if (stroke(x, y)) rgb(30, 50, 140) else null }, w, h, black = true)!!
        assertTrue(cut.px.all { it and 0xFFFFFF == 0 })
    }

    @Test
    fun barePaperHasNoSignature() {
        assertNull(SignatureCut.of(page { _, _ -> null }, w, h))
    }

    @Test
    fun chalkComesOutDarkOnWhite() {
        val px = page(from = 40, to = 90) { x, y -> if (stroke(x, y)) rgb(225, 225, 215) else null }
        val map = InkMap.onBoard(px, w, h)
        assertTrue(map.lightOnDark)
        val out = map.blackOnWhite()
        assertTrue((out[143 * w + 200] and 0xFF) < 60)
        assertEquals(255, out[250 * w + 500] and 0xFF)
    }

    @Test
    fun faintMarkerOnGlaringWhiteboard() {
        val px = page(from = 250, to = 150) { x, y -> if (stroke(x, y)) (250 - 100 * x / w).let { rgb(it, it - 60, it - 55) } else null }
        val map = InkMap.onBoard(px, w, h)
        assertFalse(map.lightOnDark)
        val out = map.blackOnWhite()
        assertTrue((out[143 * w + 200] and 0xFF) < 60)
        assertTrue((out[143 * w + 480] and 0xFF) < 60)
        assertEquals(255, out[250 * w + 500] and 0xFF)
    }

    private fun piece(text: String, top: Float, height: Float = 20f, left: Float = 0f) = OcrPiece(
        TextBox(
            listOf(Pt(left, top), Pt(left + 200, top), Pt(left + 200, top + height), Pt(left, top + height)), 0.9f,
        ),
        text,
    )

    @Test
    fun boardBecomesAMemo() {
        val pieces = listOf(
            piece("출시 회의", 0f, 40f), piece("• 디자인 확정", 60f), piece("1. 금요일까지 시안", 90f), piece("~", 120f), piece("테스트 2주", 150f),
        )
        assertEquals(
            "칠판 메모 (2026. 12. 23.)\n\n출시 회의\n- 디자인 확정\n1. 금요일까지 시안\n- 테스트 2주",
            BoardMemo.of(pieces, LocalDate.of(2026, 12, 23)),
        )
        assertEquals("", BoardMemo.of(emptyList(), LocalDate.of(2026, 12, 23)))
    }
}
