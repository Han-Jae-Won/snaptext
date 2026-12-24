package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Test

class QuoteCardTest {
    private fun wrap(text: String, width: Int) = QuoteCard.wrap(text, width.toFloat()) { it.length.toFloat() }

    @Test
    fun breaksBetweenWords() {
        assertEquals(listOf("가장 어두운", "밤도 끝난다"), wrap("가장  어두운 밤도 끝난다", 7))
        assertEquals(listOf("첫 줄", "둘째 줄"), wrap("첫 줄\n둘째 줄", 10))
    }

    @Test
    fun splitsAWordLongerThanALineWithoutLosingAnything() {
        assertEquals(listOf("아", "가나다라마", "바사 자"), wrap("아 가나다라마바사 자", 5))
        assertEquals(listOf("가"), wrap("가", 0))
        assertEquals("가나다😀라마", wrap("가나다😀라마", 4).joinToString(""))
        assertEquals(listOf("가나다", "😀라마"), wrap("가나다😀라마", 4))
    }
}
