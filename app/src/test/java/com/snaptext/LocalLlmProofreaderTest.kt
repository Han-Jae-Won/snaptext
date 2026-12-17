package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLlmProofreaderTest {
    @Test
    fun promptUsesChatTemplateAndKeepsText() {
        val p = LocalLlmProofreader.buildPrompt("안녕하세 요")
        assertTrue(p.startsWith("<|im_start|>system\n"))
        assertTrue(p.contains("<|im_start|>user\n안녕하세 요<|im_end|>"))
        assertTrue(p.endsWith("<|im_start|>assistant\n"))
    }

    @Test
    fun acceptsSmallTypoFixes() {
        assertEquals("안녕하세요 반갑습니다", LocalLlmProofreader.acceptOrKeep("안넝하세요 반갑습니댜", "안녕하세요 반갑습니다<|im_end|>"))
    }

    @Test
    fun rejectsRewritesAndEmptyOutput() {
        val input = "회의는 12월 20일 오후 3시에 2층 대회의실에서 진행합니다"
        assertEquals(input, LocalLlmProofreader.acceptOrKeep(input, "회의 일정: 12/20 15시"))
        assertEquals(input, LocalLlmProofreader.acceptOrKeep(input, "   "))
    }
}
