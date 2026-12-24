package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordFinderTest {
    private fun box(x: Float, w: Float) = TextBox(listOf(Pt(x, 0f), Pt(x + w, 0f), Pt(x + w, 10f), Pt(x, 10f)), 1f)

    /** A line whose words are 10 wide per letter, with a gap of 10 between them. */
    private fun line(text: String): OcrPiece {
        var x = 0f
        val words = text.split(" ").map { w -> OcrWord(box(x, w.length * 10f), w).also { x += w.length * 10f + 10f } }
        return OcrPiece(box(0f, x - 10f), text, words)
    }

    private fun spans(text: String, vararg words: String) =
        WordFinder.find(listOf(line(text)), words.toList()).map { Triple(it.word, it.corners[0].x, it.corners[1].x) }

    @Test
    fun marksJustTheWord() {
        assertEquals(listOf(Triple("땅콩", 30f, 50f)), spans("밀,대두,땅콩,우유".substring(2), "땅콩").map { it })
        assertEquals(listOf(Triple("우유", 30f, 50f), Triple("우유", 60f, 80f)), spans("우리 우유 우유", "우유"))
    }

    @Test
    fun spacesAndCapitalsDontMatter() {
        assertEquals(listOf(Triple("아몬드우유", 0f, 60f)), spans("아몬드 우유", "아몬드우유"))
        assertEquals(listOf(Triple("cafe latte", 0f, 90f)), spans("CafeLatte", "cafe latte"))
    }

    @Test
    fun severalWordsAndNone() {
        assertEquals(listOf("대두", "우유"), spans("대두 우유", "대두", "우유", "땅콩").map { it.first })
        assertTrue(spans("대두 우유", " ", "·").isEmpty())
    }

    @Test
    fun turnsPointsBack() {
        // The top right corner of a picture 100 wide is the top left one after a quarter turn to the left.
        assertEquals(Pt(100f, 0f), WordFinder.turnedBack(Pt(0f, 0f), 100))
        assertEquals(Pt(0f, 0f), WordFinder.turnedBack(Pt(0f, 100f), 100))
        assertEquals(Pt(100f, 200f), WordFinder.turnedBack(Pt(200f, 0f), 100))
    }
}
