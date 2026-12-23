package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingChoiceTest {
    private fun result(text: String, sure: Float, handwriting: Boolean = false): OcrResult {
        val box = TextBox(listOf(Pt(0f, 0f), Pt(100f, 0f), Pt(100f, 20f), Pt(0f, 20f)), sure)
        val pieces = if (text.isEmpty()) emptyList() else listOf(OcrPiece(box, text))
        return OcrResult(text, pieces, pieces.size, 100, 100, 0, handwriting = handwriting)
    }

    private val ko = OcrLanguage.KOREAN

    @Test
    fun autoTriesAgainOnlyWhenPrintReadsPoorly() {
        assertFalse(HandwritingChoice.shouldTry(ReadMode.AUTO, ko, result("영수증 합계 12,000원", 0.95f)))
        assertTrue(HandwritingChoice.shouldTry(ReadMode.AUTO, ko, result("영수증 합계 12,000원", 0.3f)))
        assertTrue(HandwritingChoice.shouldTry(ReadMode.AUTO, ko, result("", 0f)))
        assertTrue(HandwritingChoice.shouldTry(ReadMode.AUTO, ko, result("가", 0.99f)))
    }

    @Test
    fun theSwitchDecidesOverTheReading() {
        assertFalse(HandwritingChoice.shouldTry(ReadMode.PRINT, ko, result("", 0f)))
        assertTrue(HandwritingChoice.shouldTry(ReadMode.HANDWRITING, ko, result("또렷한 인쇄 글자", 0.99f)))
        assertFalse("영문 전용", HandwritingChoice.shouldTry(ReadMode.AUTO, OcrLanguage.ENGLISH, result("", 0f)))
    }

    @Test
    fun showsTheReadingWithMoreSureText() {
        val good = result("우유 두 개 사기", 0.95f, handwriting = true)
        val bad = result("으", 0.4f)
        assertSame(good, HandwritingChoice.better(ReadMode.AUTO, bad, good))
        val print = result("영수증 합계 12,000원", 0.7f)
        assertSame(print, HandwritingChoice.better(ReadMode.AUTO, print, result("영", 0.9f, handwriting = true)))
    }

    @Test
    fun chosenHandwritingWinsUnlessNothingWasRead() {
        val print = result("영수증 합계 12,000원", 0.9f)
        val hand = result("영수", 0.8f, handwriting = true)
        assertSame(hand, HandwritingChoice.better(ReadMode.HANDWRITING, print, hand))
        assertSame(print, HandwritingChoice.better(ReadMode.HANDWRITING, print, result("", 0f, handwriting = true)))
    }

    @Test
    fun onlyUnsureHandwritingIsHardToRead() {
        assertTrue(HandwritingChoice.isHardToRead(result("귀광양이", 0.5f, handwriting = true)))
        assertFalse(HandwritingChoice.isHardToRead(result("고양이", 0.95f, handwriting = true)))
        assertFalse(HandwritingChoice.isHardToRead(result("고양이", 0.5f)))
        assertEquals(0f, HandwritingChoice.confidence(result("", 0f)))
    }
}
