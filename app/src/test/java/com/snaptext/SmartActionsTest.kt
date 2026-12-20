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

        val actions = SmartActions.extract(sample, today = java.time.LocalDate.of(2026, 12, 1))
        assertEquals(5, actions.size)
        assertEquals(SmartAction(SmartActionType.URL, "https://example.com/guide", "example.com/guide"), actions[0])
        assertEquals(SmartAction(SmartActionType.EMAIL, "help@example.com", "help@example.com"), actions[1])
        assertEquals(SmartAction(SmartActionType.PHONE, "010-1234-5678", "010-1234-5678"), actions[2])
        assertEquals(SmartAction(SmartActionType.ACCOUNT, "110-123-456789", "110-123-456789"), actions[3])
        assertEquals(SmartActionType.EVENT, actions[4].type)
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
        assertTrue(actions.none { it.type == SmartActionType.ACCOUNT })
    }

    @Test
    fun readsBusinessCardAsContact() {
        val card = """
            ㈜스냅텍스트
            홍길동 팀장
            010-9876-5432
            gildong@snaptext.dev
        """.trimIndent()
        val contact = SmartActions.extract(card).first()
        assertEquals(SmartActionType.CONTACT, contact.type)
        assertEquals("홍길동", contact.extras["name"])
        assertEquals("010-9876-5432", contact.extras["phone"])
        assertEquals("gildong@snaptext.dev", contact.extras["email"])
        assertEquals("㈜스냅텍스트", contact.extras["company"])
    }

    @Test
    fun plainPhoneNumberIsNotAContact() {
        assertTrue(SmartActions.extract("전화 010-1234-5678").none { it.type == SmartActionType.CONTACT })
    }

    @Test
    fun readsEventDateAndTime() {
        val today = java.time.LocalDate.of(2026, 12, 1)
        val a = SmartActions.extract("송년회 안내\n12월 24일 오후 7시 30분 강남역", today = today).first { it.type == SmartActionType.EVENT }
        assertEquals("2026-12-24", a.extras["date"])
        assertEquals("19:30", a.extras["time"])
        assertEquals("송년회 안내", a.extras["title"])
        val b = SmartActions.extract("일시: 2027.01.05 14:00", today = today).first { it.type == SmartActionType.EVENT }
        assertEquals("2027-01-05", b.extras["date"])
        assertEquals("14:00", b.extras["time"])
    }

    @Test
    fun readsAddressParcelAndWifi() {
        val text = """
            주소: 서울 강남구 테헤란로 123
            운송장번호: 6123-4567-8901
            Wi-Fi: Cafe_5G
            PW: coffee1234
        """.trimIndent()
        val actions = SmartActions.extract(text)
        assertEquals("서울 강남구 테헤란로 123", actions.first { it.type == SmartActionType.ADDRESS }.value)
        assertEquals("612345678901", actions.first { it.type == SmartActionType.PARCEL }.value)
        assertTrue(actions.none { it.type == SmartActionType.ACCOUNT })
        val wifi = actions.first { it.type == SmartActionType.WIFI }
        assertEquals("Cafe_5G", wifi.extras["ssid"])
        assertEquals("coffee1234", wifi.extras["password"])
    }
}
