package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ExactTextTest {
    private fun read(vararg lines: String): OcrResult {
        val pieces = lines.mapIndexed { i, t ->
            val y = i * 40f
            OcrPiece(TextBox(listOf(Pt(0f, y), Pt(t.length * 20f, y), Pt(t.length * 20f, y + 20), Pt(0f, y + 20)), 0.9f), t)
        }
        return OcrResult(lines.joinToString("\n"), pieces, pieces.size, 1000, 1000, 0)
    }

    private fun lines(exact: String, vararg read: String) =
        ExactText.correct(read(*read), exact, mergeParagraphs = false).pieces.map { it.text }

    @Test
    fun putsBackDroppedAndMisreadLetters() {
        val exact = "회의 안내문\r\n담당 홍길동 과장 010-1234-5678\r\n합계 1,250,000원"
        assertEquals(
            listOf("회의 안내문", "담당 홍길동 과장 010-1234-5678", "합계 1,250,000원"),
            lines(exact, "회의 안내문", "담당 홍길동 과장 10-1234-5678", "합계 1,260,000원"),
        )
        // The dropped letter was the first of the line.
        assertEquals(listOf("010-1234-5678"), lines("전화\n010-1234-5678\n", "10-1234-5678"))
    }

    @Test
    fun correctsTheJoinedTextToo() {
        assertEquals("010-1234-5678", ExactText.correct(read("10-1234-5678"), "010-1234-5678", false).text)
    }

    @Test
    fun keepsTheReadingWhenThePdfTextIsNoHelp() {
        val scan = read("계약서 제1조 목적", "이 계약은 다음과 같다")
        assertSame(scan, ExactText.correct(scan, "", false))
        assertSame(scan, ExactText.correct(scan, "Scanned by App 1/3", false))
        assertSame(scan, ExactText.correct(scan, "\uE001\uE002\uE003\uE004\uE005\uE006\uE007\uE008", false))
    }

    @Test
    fun leavesALineThatCouldBeEitherOfTwo() {
        assertEquals(listOf("금액 1,000원"), lines("금액 2,000원\n금액 3,000원", "금액 1,000원"))
        // Read right, though another line is close.
        assertEquals(listOf("금액 2,000원"), lines("금액 2,000원\n금액 3,000원", "금액 2,000원"))
    }
}
