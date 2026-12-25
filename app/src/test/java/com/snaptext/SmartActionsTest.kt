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

    private fun events(text: String, today: java.time.LocalDate) =
        SmartActions.extract(text, today = today).filter { it.type == SmartActionType.EVENT }

    @Test
    fun aDateWithoutAYearIsTheNextOne() {
        val today = java.time.LocalDate.of(2026, 12, 24)
        assertEquals("2027-01-05", events("개학 안내\n1월 5일 09:00", today).single().extras["date"])
        // A few days ago is still this year's.
        assertEquals("2026-12-20", events("12월 20일 회의", today).single().extras["date"])
        assertEquals("2026-12-24", events("12월 24일", today).single().extras["date"])
        // The weekday settles it: 5 October was a Monday in 2026 and is a Tuesday in 2027.
        assertEquals("2026-10-05", events("10월 5일(월)", today).single().extras["date"])
        assertEquals("2027-10-05", events("10월 5일 화요일", today).single().extras["date"])
        // Not misread as a weekday: "일" of the next word.
        assertEquals("2027-01-05", events("1월 5일 월급날", today).single().extras["date"])
        // 29 February only exists in 2028.
        assertTrue(events("2월 29일", today).isEmpty())
    }

    @Test
    fun everyDateOfANoticeIsAnEvent() {
        val today = java.time.LocalDate.of(2026, 12, 24)
        val all = events("겨울 일정 안내\n1월 5일(화) 개학식 09:00\n1월 12일 오후 2시 신체검사\n2월 3일 ~ 2월 5일 졸업 여행\n발행일 2026.12.01", today)
        assertEquals(listOf("2027-01-05", "2027-01-12", "2027-02-03"), all.map { it.extras["date"] })
        assertEquals(listOf("개학식", "신체검사", "졸업 여행"), all.map { it.extras["title"] })
        assertEquals(listOf("09:00", "14:00", null), all.map { it.extras["time"] })
        assertEquals("2027-02-05", all[2].extras["end"])
        assertEquals("일정 · 2027년 1월 5일 09:00 개학식", all[0].label)
    }

    @Test
    fun timesBelongToTheirOwnDate() {
        val today = java.time.LocalDate.of(2026, 3, 1)
        val all = events("3월 5일 10시, 3월 6일 오전 12시 30분", today)
        assertEquals(listOf("10:00", "00:30"), all.map { it.extras["time"] })
        // Only past dates: the first one, as a last resort.
        assertEquals(listOf("2025-05-01"), events("2025.05.01 / 2025.06.01", today).map { it.extras["date"] })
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

    @Test
    fun midnightAndEarlyAfternoon() {
        val today = java.time.LocalDate.of(2026, 12, 25)
        fun at(text: String) = events(text, today).single().let { it.extras["date"] to it.extras["time"] }
        assertEquals("2027-01-01" to "00:00", at("송년회 12월 31일 밤 12시"))
        assertEquals("2026-12-31" to "23:00", at("송년회 12월 31일 밤 11시"))
        assertEquals("2026-12-31" to "13:00", at("송년회 12월 31일 낮 1시"))
        assertEquals("2026-12-31" to "12:00", at("송년회 12월 31일 낮 12시"))
    }
}
