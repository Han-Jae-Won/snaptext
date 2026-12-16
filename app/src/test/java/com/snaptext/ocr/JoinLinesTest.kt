package com.snaptext.ocr

import org.junit.Assert.assertEquals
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
    fun returnsEmptyForEmptyInput() {
        assertEquals("", joinLines(emptyList(), mergeParagraphs = true))
    }
}
