package com.snaptext.ocr

import com.snaptext.HashTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagVoteTest {
    private fun box(left: Float, right: Float) =
        TextBox(listOf(Pt(left, 0f), Pt(right, 0f), Pt(right, 95f), Pt(left, 95f)), 0.6f)

    // Boxes measured on a real photo of a monitor: "#a #사과 #bee 안녕하세요."
    private val places = listOf(108f to 235f, 286f to 554f, 608f to 855f, 918f to 1470f)
    private fun reading(line: String) = line.split(" ").mapIndexed { i, t -> OcrWord(box(places[i].first, places[i].second), t) }
    private fun piece(line: String) = OcrPiece(box(108f, 1470f), line, reading(line))
    private fun vote(base: String, vararg readings: String) = voteTags(listOf(piece(base)), readings.map(::reading))[0].text

    @Test
    fun fixesTheMonitorPhoto() {
        val text = vote(
            "a #사고과 #bee 안녕하세요.",
            "a #사과 #bee 안녕하세요.", "a 좋사과 #bee 안녕하세요.", "a #사과 #bee 인녕하세요.", "a 사고과 #bee 안녕하세요.",
        )
        assertEquals("#a #사과 #bee 안녕하세요.", text)
        assertEquals("#a #사과 #bee", HashTags.join(text))
    }

    @Test
    fun oneHashIsEnoughOnlyNextToASureTag() {
        assertEquals("가 나 다 라", vote("가 나 다 라", "가 #나 다 라", "가 나 다 라"))
        assertNull(voteTag(listOf("사과", "#사과")))
        assertEquals("#사과", voteTag(listOf("사과", "#사과", "s사과")))
    }

    @Test
    fun ordinaryWordsStayAsRead() {
        assertEquals("C# 사과 bee 안녕하세요.", vote("C# 사과 bee 안녕하세요.", "C# 사고 bee 인녕하세요.", "C# 사고 bee 인녕하세요."))
        // 좋 at the start of a real word isn't a # unless some reading saw one.
        assertNull(voteTag(listOf("좋사과", "사과", "좋사과")))
    }

    @Test
    fun joinsAHashReadApartFromItsWord() {
        val apart = listOf(OcrWord(box(286f, 330f), "#"), OcrWord(box(345f, 554f), "사과"))
        val base = OcrPiece(box(286f, 554f), "사과", listOf(OcrWord(box(345f, 554f), "사과")))
        assertEquals("#사과", voteTags(listOf(base), listOf(apart, apart))[0].text)
    }
}
