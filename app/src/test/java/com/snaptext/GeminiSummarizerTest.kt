package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiSummarizerTest {
    @Test
    fun buildsPromptWithStyleInstructionAndSourceText() {
        val prompt = GeminiSummarizer.buildPrompt("  회의 내용 테스트  ", SummaryStyle.BULLET)
        assertTrue(prompt.contains("불릿"))
        assertTrue(prompt.contains("회의 내용 테스트"))

        val brief = GeminiSummarizer.buildPrompt("긴 본문", SummaryStyle.BRIEF)
        assertTrue(brief.contains("3문장"))
        assertTrue(brief.contains("긴 본문"))

        val action = GeminiSummarizer.buildPrompt("2026-12-20 오후 3시", SummaryStyle.ACTION)
        assertTrue(action.contains("날짜"))
        assertTrue(action.contains("2026-12-20 오후 3시"))
    }

    @Test
    fun mapsHttpErrorsToFriendlyKoreanMessages() {
        assertTrue(GeminiSummarizer.friendlyHttpError(401, null).contains("API 키"))
        assertTrue(GeminiSummarizer.friendlyHttpError(400, "API key not valid").contains("API 키"))
        assertTrue(GeminiSummarizer.friendlyHttpError(429, null).contains("한도"))
        assertTrue(GeminiSummarizer.friendlyHttpError(503, null).contains("503"))
    }

    @Test
    fun proofreadPromptOnlyAsksForTypoFixes() {
        val prompt = GeminiSummarizer.buildProofreadPrompt("  안녕하세 요\n두번째 줄  ")
        assertTrue(prompt.contains("오타"))
        assertTrue(prompt.contains("요약하거나"))
        assertTrue(prompt.endsWith("안녕하세 요\n두번째 줄"))
        assertTrue(GeminiSummarizer.PROOFREAD_MODELS.first().contains("lite"))
    }

    @Test
    fun stripsCodeFencesFromProofreadOutput() {
        assertEquals("고친 문장", GeminiSummarizer.cleanProofreadOutput("```text\n고친 문장\n```"))
        assertEquals("그대로", GeminiSummarizer.cleanProofreadOutput("  그대로 \n"))
    }
}
