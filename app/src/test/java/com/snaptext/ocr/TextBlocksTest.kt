package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class TextBlocksTest {
    private fun line(l: Float, t: Float, r: Float, text: String, h: Float = 20f, a: Float = 0f) = OcrPiece(
        TextBox(listOf(Pt(l, t), Pt(r, t), Pt(r, t + h), Pt(l, t + h)).map { Pt(it.x * cos(a) - it.y * sin(a), it.x * sin(a) + it.y * cos(a)) }, 0.9f), text,
    )

    @Test fun wrappedSentenceIsOneBlock() {
        val b = textBlocks(listOf(line(0f, 0f, 400f, "이 건물은 화재 예방을 위해"), line(0f, 26f, 398f, "모든 층에서 담배를 피우는 것을"), line(0f, 52f, 150f, "금지합니다")))
        assertEquals(listOf("이 건물은 화재 예방을 위해 모든 층에서 담배를 피우는 것을 금지합니다"), b.map { it.text })
        assertEquals(3, b[0].lineCount)
        assertEquals(72f, b[0].box.maxY, 0.1f)
    }

    @Test fun menuItemsStayApart() {
        val b = textBlocks(listOf(line(0f, 0f, 100f, "김치찌개"), line(0f, 26f, 100f, "된장찌개"), line(0f, 52f, 90f, "비빔밥")))
        assertEquals(3, b.size)
    }

    @Test fun numberedItemsStayApart() {
        val b = textBlocks(listOf(line(0f, 0f, 400f, "1. 손을 깨끗이 씻고 들어오세요"), line(0f, 26f, 400f, "2. 음식물은 가지고 들어오지 마세요")))
        assertEquals(2, b.size)
    }

    @Test fun columnsAreNotMixed() {
        val b = textBlocks(
            listOf(
                line(0f, 0f, 300f, "왼쪽 첫 줄"), line(340f, 2f, 640f, "오른쪽 첫 줄"),
                line(0f, 26f, 200f, "왼쪽 둘째 줄"), line(340f, 28f, 500f, "오른쪽 둘째 줄"),
            ),
        )
        assertEquals(setOf("왼쪽 첫 줄 왼쪽 둘째 줄", "오른쪽 첫 줄 오른쪽 둘째 줄"), b.map { it.text }.toSet())
    }

    @Test fun tiltedPhotoKeepsItsAngle() {
        val b = textBlocks(listOf(line(0f, 0f, 400f, "기울어진 사진의 첫째 줄", a = 0.2f), line(0f, 26f, 200f, "둘째 줄", a = 0.2f))).single()
        assertEquals(0.2f, b.box.angle(), 0.01f)
        assertTrue(b.box.width in 395f..405f && b.box.height in 44f..48f)
    }

    @Test fun rowsKeepThePiecesOwnBoxes() {
        val a = line(200f, 1f, 300f, "b"); val c = line(0f, 0f, 100f, "a"); val d = line(0f, 60f, 100f, "c")
        assertEquals(listOf(listOf(c, a), listOf(d)), rowsOf(listOf(a, d, c)))
    }
}
