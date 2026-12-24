package com.snaptext

import com.snaptext.ocr.OcrPiece
import com.snaptext.ocr.OcrResult
import com.snaptext.ocr.Pt
import com.snaptext.ocr.TextBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WordFixesTest {
    private fun fixes(vararg pairs: Pair<String, String>) = pairs.mapIndexed { i, (w, r) -> WordFix(i.toLong(), w, r) }
    private val name = fixes("김천수" to "김철수")

    @Test
    fun wholeWordsWithOrWithoutAnEnding() {
        assertEquals("김철수 과장, 김철수는 (김철수) #김철수", WordFixes.apply("김천수 과장, 김천수는 (김천수) #김천수", name))
        assertEquals("SnapText를 SnapText", WordFixes.apply("SnapTexl를 SnapTexl", fixes("SnapTexl" to "SnapText")))
    }

    @Test
    fun wordsThatOnlyContainItStay() {
        val text = "김천수산 새김천수 천수"
        assertEquals(text, WordFixes.apply(text, name))
        assertEquals("재주도 제주", WordFixes.apply("재주도 재주", fixes("재주" to "제주", "재주도" to "재주도")))
    }

    @Test
    fun aCorrectedWordIsNotCorrectedAgain() {
        assertEquals("나무 다리", WordFixes.apply("가지 나무", fixes("가지" to "나무", "나무" to "다리")))
    }

    @Test
    fun severalWordsAndSpecialLetters() {
        assertEquals("스냅텍스트 C++ $1", WordFixes.apply("스냅  텍스트 C# \$1".replace("C#", "Cpp"), fixes("스냅 텍스트" to "스냅텍스트", "Cpp" to "C++")))
        assertEquals("A\$1", WordFixes.apply("abc", fixes("abc" to "A\$1")))
    }

    @Test
    fun piecesAndTextAreBothCorrected() {
        val box = TextBox(listOf(Pt(0f, 0f), Pt(9f, 0f), Pt(9f, 9f), Pt(0f, 9f)), 1f)
        val fixed = WordFixes.apply(OcrResult("담당 김천수", listOf(OcrPiece(box, "담당 김천수")), 1, 10, 10, 0), name)
        assertEquals("담당 김철수", fixed.text)
        assertEquals("담당 김철수", fixed.pieces.single().text)
    }

    @Test
    fun learnsAMisreadName() {
        assertEquals(listOf("김천수" to "김철수"), WordFixes.learn("담당자 김천수는 내일\n온다", "담당자 김철수는 내일\n온다"))
        assertEquals(listOf("스냅 텍스트" to "스냅텍스트"), WordFixes.learn("이 스냅 텍스트 앱", "이 스냅텍스트 앱"))
        assertEquals(listOf("김천수" to "김철수", "이영회" to "이영희"), WordFixes.learn("김천수, 이영회.", "김철수, 이영희."))
    }

    @Test
    fun shortWordsKeepWhatLooksLikeAnEnding() {
        assertEquals(listOf("재주도" to "제주도"), WordFixes.learn("재주도 여행", "제주도 여행"))
    }

    @Test
    fun rewordingAndNumbersTeachNothing() {
        assertEquals(emptyList<Any>(), WordFixes.learn("회의는 3시", "미팅은 3시"))
        assertEquals(emptyList<Any>(), WordFixes.learn("합계 12,000원", "합계 13,000원"))
        assertEquals(emptyList<Any>(), WordFixes.learn("메모", "메모 한 줄 더"))
        assertEquals(emptyList<Any>(), WordFixes.learn("지울 말 남길 말", "남길 말"))
        assertEquals(emptyList<Any>(), WordFixes.learn("끝.", "끝"))
        assertEquals(emptyList<Any>(), WordFixes.learn("", "새 글"))
    }

    @Test
    fun goingBackTakesTheFixOut() {
        assertEquals(emptyList<Any>(), WordFixes.add(name, "김철수", "김천수", 9))
    }

    @Test
    fun correctingACorrectionChangesIt() {
        val list = WordFixes.add(name, "김철수", "김칠수", 9)
        assertEquals("김칠수", WordFixes.apply("김천수", list))
    }

    @Test
    fun theSameWordIsKeptOnce() {
        assertEquals(listOf(WordFix(9, "김천수", "김칠수")), WordFixes.add(name, " 김천수 ", "김칠수", 9))
    }

    @Test
    fun tooLittleToGoBy() {
        assertFalse(WordFixes.isUsable("이", "의"))
        assertFalse(WordFixes.isUsable("120", "12O"))
        assertFalse(WordFixes.isUsable("김천수", " "))
        assertEquals(name, WordFixes.add(name, "이", "의", 9))
    }
}
