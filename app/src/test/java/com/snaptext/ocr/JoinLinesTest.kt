package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinLinesTest {
    private fun box(x: Float, y: Float, w: Float = 50f) =
        TextBox(listOf(Pt(x, y), Pt(x + w, y), Pt(x + w, y + 20), Pt(x, y + 20)), 1f)

    @Test
    fun groupsPiecesOnTheSameRow() {
        val text = joinLines(listOf(box(100f, 0f) to "world", box(0f, 2f) to "hello", box(0f, 40f) to "next"))
        assertEquals("hello world\nnext", text)
    }

    @Test
    fun mergeParagraphsJoinsWrappedLinesOnly() {
        val items = listOf(
            box(0f, 0f, 400f) to "첫 줄이 오른쪽 끝까지",
            box(0f, 26f, 150f) to "이어지는 줄",
            box(0f, 52f, 120f) to "짧은 줄",
            box(0f, 78f, 120f) to "다음 항목",
        )
        assertEquals("첫 줄이 오른쪽 끝까지 이어지는 줄\n짧은 줄\n다음 항목", joinLines(items, mergeParagraphs = true))
        assertEquals(4, joinLines(items).lines().size)
    }

    @Test
    fun keepsSentenceEndsAsLineBreaks() {
        val items = listOf(box(0f, 0f, 400f) to "문장이 끝났어요.", box(0f, 26f, 150f) to "새 문장")
        assertEquals("문장이 끝났어요.\n새 문장", joinLines(items, mergeParagraphs = true))
    }

    @Test
    fun joinsHyphenatedEnglishWordsAcrossWrappedLines() {
        val items = listOf(
            box(0f, 0f, 400f) to "auto- ",
            box(0f, 26f, 150f) to "matic",
        )
        assertEquals("automatic", joinLines(items, mergeParagraphs = true))
    }

    @Test
    fun keepsParagraphBreakOnLargeVerticalGap() {
        val items = listOf(
            box(0f, 0f, 400f) to "첫 문단 마지막 줄",
            box(0f, 50f, 200f) to "둘째 문단 첫 줄",
        )
        assertEquals("첫 문단 마지막 줄\n둘째 문단 첫 줄", joinLines(items, mergeParagraphs = true))
    }

    @Test
    fun readsTwoColumnPageColumnByColumn() {
        // Rows of both columns sit at the same heights, as in a typeset two-column page.
        val items = listOf(
            box(0f, 0f, 400f) to "왼쪽 첫 줄",
            box(460f, 0f, 400f) to "오른쪽 첫 줄",
            box(0f, 26f, 400f) to "왼쪽 둘째 줄",
            box(460f, 26f, 400f) to "오른쪽 둘째 줄",
            box(0f, 52f, 400f) to "왼쪽 셋째 줄",
            box(460f, 52f, 400f) to "오른쪽 셋째 줄",
        )
        assertEquals(
            "왼쪽 첫 줄\n왼쪽 둘째 줄\n왼쪽 셋째 줄\n오른쪽 첫 줄\n오른쪽 둘째 줄\n오른쪽 셋째 줄",
            joinLines(items),
        )
    }

    @Test
    fun readsTitleBeforeColumns() {
        val items = listOf(
            box(0f, 0f, 860f) to "제목",
            box(0f, 50f, 400f) to "왼쪽 1",
            box(460f, 62f, 400f) to "오른쪽 1",
            box(0f, 76f, 400f) to "왼쪽 2",
            box(460f, 88f, 400f) to "오른쪽 2",
        )
        assertEquals("제목\n왼쪽 1\n왼쪽 2\n오른쪽 1\n오른쪽 2", joinLines(items))
    }

    @Test
    fun keepsReceiptRowsTogether() {
        val items = listOf(
            box(0f, 0f, 300f) to "아메리카노",
            box(600f, 0f, 80f) to "4,500",
            box(0f, 26f, 300f) to "카페라떼",
            box(600f, 26f, 80f) to "5,000",
            box(0f, 52f, 300f) to "합계",
            box(600f, 52f, 80f) to "9,500",
        )
        assertEquals("아메리카노 4,500\n카페라떼 5,000\n합계 9,500", joinLines(items))
    }

    private fun rotated(b: TextBox, deg: Double): TextBox {
        val a = Math.toRadians(deg)
        val c = Math.cos(a).toFloat()
        val s = Math.sin(a).toFloat()
        return TextBox(b.corners.map { Pt(it.x * c - it.y * s, it.x * s + it.y * c) }, b.score)
    }

    @Test
    fun keepsRowsTogetherOnTiltedPhoto() {
        // A receipt photographed at 8 degrees: the price sits ~80px lower than its item name.
        val items = listOf(
            box(0f, 0f, 300f) to "아메리카노",
            box(600f, 0f, 80f) to "4,500",
            box(0f, 30f, 300f) to "카페라떼",
            box(600f, 30f, 80f) to "5,000",
        ).map { (b, t) -> rotated(b, 8.0) to t }
        assertEquals("아메리카노 4,500\n카페라떼 5,000", joinLines(items))
    }

    @Test
    fun doesNotMergeShortListItems() {
        val items = listOf(box(0f, 0f, 40f) to "사과", box(0f, 26f, 60f) to "바나나")
        assertEquals("사과\n바나나", joinLines(items, mergeParagraphs = true))
    }

    @Test
    fun tableTextSeparatesCellsWithTabs() {
        val items = listOf(
            box(0f, 0f, 60f) to "아메리카노",
            box(64f, 0f, 30f) to "ICE",
            box(600f, 0f, 80f) to "4,500",
            box(0f, 26f, 60f) to "합계",
            box(600f, 26f, 80f) to "4,500",
        )
        assertEquals("아메리카노 ICE\t4,500\n합계\t4,500", joinLinesAsTable(items))
    }

    private fun piece(x: Float, y: Float, text: String, score: Float, w: Float = 200f) =
        OcrPiece(TextBox(listOf(Pt(x, y), Pt(x + w, y), Pt(x + w, y + 20), Pt(x, y + 20)), score), text)

    @Test
    fun fixesDigitLookalikesOnlyInNumbers() {
        assertEquals("010-1234-5678", fixDigits("O1O-1234-5678"))
        assertEquals("합계 13,000원", fixDigits("합계 13,OOO원"))
        assertEquals("110-123-456789", fixDigits("11O-123-456789"))
        assertEquals("2026.12.21", fixDigits("2O26.12.21"))
        // Words and short codes stay as they are.
        assertEquals("Hello World", fixDigits("Hello World"))
        assertEquals("Galaxy S10 OLED", fixDigits("Galaxy S10 OLED"))
        assertEquals("ABC123", fixDigits("ABC123"))
        assertEquals("10cm", fixDigits("10cm"))
    }

    @Test
    fun leavesProductNamesAndCodesAlone() {
        // Letter groups next to a number are part of a name or code, not misread digits.
        assertEquals("ISO-9001", fixDigits("ISO-9001"))
        assertEquals("B-52", fixDigits("B-52"))
        assertEquals("Model S-10", fixDigits("Model S-10"))
        assertEquals("IS-95", fixDigits("IS-95"))
        assertEquals("DB2-10", fixDigits("DB2-10"))
        assertEquals("IO-1234", fixDigits("IO-1234"))
        // A lookalike that sits between digits is still fixed.
        assertEquals("1123-4567", fixDigits("1l23-4567"))
        assertEquals("010-1234-5678", fixDigits("O1O-1234-5678"))
    }

    @Test
    fun prefersLatinEngineForLinesWithoutHangul() {
        val kor = listOf(piece(0f, 0f, "안녕하세요", 0.9f), piece(0f, 40f, "WWW.SNAPTEXT.C0M", 0.7f))
        val lat = listOf(piece(2f, 1f, "Aniyeong", 0.5f), piece(1f, 41f, "www.snaptext.com", 0.8f))
        val merged = mergeLatinLines(kor, lat)
        assertEquals("안녕하세요", merged[0].text)
        assertEquals("www.snaptext.com", merged[1].text)
    }

    @Test
    fun scoresFragmentsLow() {
        val clean = listOf(piece(0f, 0f, "영수증 합계 13,000원", 0.9f))
        val noisy = listOf("ㅁ", "ㅣ", "o", "=", "ㅡ").mapIndexed { i, t -> piece(0f, i * 30f, t, 0.4f) }
        assertTrue(textScore(clean) > textScore(noisy))
        assertTrue(looksPoor(noisy))
        assertTrue(looksFragmented(noisy))
        assertTrue(!looksPoor(clean))
    }

    @Test
    fun returnsEmptyForEmptyInput() {
        assertEquals("", joinLines(emptyList(), mergeParagraphs = true))
    }

    @Test
    fun closesStrayGapInsideMobileNumber() {
        assertEquals("담당자 010-1234-5678", fixDigits("담당자 010-1 234-5678"))
        assertEquals("010-123-4567", fixDigits("010-12 3-4567"))
        assertEquals("110-23 456-7890", fixDigits("110-23 456-7890"))
        assertEquals("010-123 456-7890", fixDigits("010-123 456-7890"))
    }

    /** Rows 26 px apart that all end at the right edge, as on a receipt. */
    private fun rows(vararg rows: Pair<String, String?>) = rows.flatMapIndexed { i, (left, right) ->
        val y = i * 26f
        if (right == null) listOf(box(0f, y, 400f) to left) else listOf(box(0f, y, 90f) to left, box(330f, y, 70f) to right)
    }

    @Test
    fun keepsReceiptRowsApart() {
        val text = joinLines(rows("행복마트 강남점" to null, "우유 1L" to "2,900", "할인" to "-1,300", "합계" to "14,000", "카드결제" to "14,000"), true)
        assertEquals("행복마트 강남점\n우유 1L 2,900\n할인 -1,300\n합계 14,000\n카드결제 14,000", text)
        // The item and its price read as one piece.
        assertEquals("우유 1L 2,900\n식빵 3,500원", joinLines(rows("우유 1L 2,900" to null, "식빵 3,500원" to null), true))
    }

    @Test
    fun keepsLabelledLinesAndListItemsApart() {
        val lines = listOf("연락처 010-1234-5678", "메일 a@example.com", "참석자: 김천수, 이영희", "날짜: 2027년 1월 15일", "- 예산 확정", "2. 일정 공유", "제2조 보증금")
        assertEquals(lines.joinToString("\n"), joinLines(rows(*lines.map { it to null }.toTypedArray()), true))
    }

    @Test
    fun stillJoinsParagraphs() {
        val text = joinLines(rows("보증금은 계약할 때 5,000,000" to null, "원을 내고 나머지는 제2조에" to null, "제2조에 적은 날 낸다" to null), true)
        assertEquals("보증금은 계약할 때 5,000,000 원을 내고 나머지는 제2조에 제2조에 적은 날 낸다", text)
    }

    @Test
    fun repairsCommasInLinks() {
        assertEquals("https://example.com/a,b 참고", fixLinks("https://example,com/a,b 참고"))
        assertEquals("www.snaptext.co.kr, 문의", fixLinks("www,snaptext.co,kr, 문의"))
        assertEquals("1,000원, example,com", fixLinks("1,000원, example,com"))
    }
}
