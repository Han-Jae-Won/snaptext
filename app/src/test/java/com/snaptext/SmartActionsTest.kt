package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartActionsTest {
    @Test
    fun extractsUrlEmailPhoneAndAccount() {
        val sample = """
            문의: help@example.com
            웹사이트: https://example.com/guide.
            전화: 010-1234-5678
            입금 계좌: 110-123-456789
            날짜: 2026-12-16
        """.trimIndent()

        val actions = SmartActions.extract(sample)
        assertEquals(4, actions.size)
        assertEquals(SmartAction(SmartActionType.URL, "https://example.com/guide", "example.com/guide"), actions[0])
        assertEquals(SmartAction(SmartActionType.EMAIL, "help@example.com", "help@example.com"), actions[1])
        assertEquals(SmartAction(SmartActionType.PHONE, "010-1234-5678", "010-1234-5678"), actions[2])
        assertEquals(SmartAction(SmartActionType.ACCOUNT, "110-123-456789", "110-123-456789"), actions[3])
    }

    @Test
    fun normalizesWwwUrlAndDeduplicates() {
        val actions = SmartActions.extract("www.snaptext.dev 그리고 https://www.snaptext.dev")
        assertEquals(1, actions.size)
        assertEquals("https://www.snaptext.dev", actions[0].value)
    }

    @Test
    fun ignoresDatesAndShortHyphenatedNumbersAsAccounts() {
        val actions = SmartActions.extract("작성일 2026-12-16, 코드 123-45-67")
        assertTrue(actions.isEmpty())
    }
}
