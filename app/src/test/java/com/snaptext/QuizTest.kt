package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizTest {
    @Test
    fun vocabularyAsksForTheMeaning() {
        assertEquals(listOf(QuizDraft("apple 사과", listOf("사과", "apple"))), Quiz.drafts("apple 사과", emptyList()))
    }

    @Test
    fun definitionAsksForTheTerm() {
        val d = Quiz.drafts("광합성: 식물이 빛으로 양분을 만드는 과정", emptyList()).single()
        assertEquals("광합성", d.answers[0])
        assertEquals("＿＿＿: 식물이 빛으로 양분을 만드는 과정", Quiz.hide(d.text, d.answers[0]))
    }

    @Test
    fun glossaryLinesStayApart() {
        val lines = listOf("측우기: 비가 내린 양을 재는 기구", "자격루: 스스로 울리는 물시계", "장영실은 두 기구를 모두 만들었다.")
        assertEquals(lines, Quiz.drafts(lines.joinToString("\n"), emptyList()).map { it.text })
    }

    @Test
    fun nounsAndFiguresAreBlanked() {
        val nouns = listOf(Noun("세종", 1), Noun("대왕", 1), Noun("훈민정음", 2), Noun("반포", 1))
        val d = Quiz.drafts("세종대왕은 1446년에 훈민정음을 반포했다.", nouns).single()
        assertTrue(d.answers.containsAll(listOf("세종대왕", "1446년", "훈민정음", "반포")))
        d.answers.forEach { assertFalse(it, Quiz.hide(d.text, it).contains(it)) }
    }

    @Test
    fun cardsDoNotAllAskTheSame() {
        val nouns = listOf(Noun("훈민정음", 2), Noun("세종", 1), Noun("백성", 1))
        val d = Quiz.drafts("훈민정음은 세종이 만든 글자이다.\n훈민정음은 백성을 위한 글자이다.", nouns)
        assertEquals(2, d.map { it.answers[0] }.distinct().size)
    }

    @Test
    fun worksWithoutNouns() {
        val d = Quiz.drafts("대한민국의 수도는 서울특별시이다.", emptyList()).single()
        assertEquals("대한민국", d.answers[0])
    }

    @Test
    fun figuresInsideLongerNumbersStay() {
        assertEquals("키는 ＿＿＿, 몸무게는 1300", Quiz.hide("키는 130, 몸무게는 1300", "130"))
    }

    @Test
    fun nothingToAsk() {
        assertEquals(emptyList<QuizDraft>(), Quiz.drafts("안녕\n네", emptyList()))
    }
}
