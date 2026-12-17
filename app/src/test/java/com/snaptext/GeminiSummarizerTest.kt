package com.snaptext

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
}
