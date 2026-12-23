package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Test

class QuotesTest {
    @Test
    fun splitsSentencesAndDropsPageNumbers() {
        val text = "가장 중요한 것은 눈에 보이지 않아. 오직 마음으로만 보아야 잘 보인다.\n“안녕!” 여우가 말했다.\n127"
        assertEquals(
            listOf("가장 중요한 것은 눈에 보이지 않아.", "오직 마음으로만 보아야 잘 보인다.", "“안녕!”", "여우가 말했다."),
            Quotes.sentences(text),
        )
    }

    @Test
    fun listNumbersStayWithTheirSentence() {
        assertEquals(listOf("1. 물을 끓인다.", "2. 면을 넣는다."), Quotes.sentences("1. 물을 끓인다.\n2. 면을 넣는다."))
    }

    @Test
    fun wrappedLinesAreJoined() {
        val text = "사막이 아름다운 것은 그것이 어딘가에 우물을\n감추고 있기 때문이라고 어린 왕자가 조용히\n말했다."
        assertEquals(listOf(text.replace('\n', ' ')), Quotes.sentences(text))
    }

    @Test
    fun neighboursBecomeOneQuote() {
        val s = listOf("가.", "나.", "다.", "라.")
        assertEquals(listOf("가. 나.", "라."), Quotes.join(s, setOf(3, 1, 0)))
        assertEquals(emptyList<String>(), Quotes.join(s, emptySet()))
    }
}
