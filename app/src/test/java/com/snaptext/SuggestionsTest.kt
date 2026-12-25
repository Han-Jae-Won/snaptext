package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SuggestionsTest {
    private val today = LocalDate.of(2026, 12, 24)
    private fun of(text: String) = Suggestions.of(text.trimIndent(), today)

    @Test
    fun receipt() {
        val s = of(
            """
            행복마트 강남점
            사업자번호 123-45-67890 대표 홍길동
            서울 강남구 테헤란로 12 TEL 02-555-1234
            2026-12-23 18:20
            우유 1 2,500
            식빵 1 3,200
            부가세 518
            합계 5,700
            카드결제 5,700 승인번호 30012345
            """,
        )
        assertTrue("$s", s is Suggestion.Receipt)
        assertEquals(5_700L, (s as Suggestion.Receipt).guess.amount)
        assertEquals("행복마트 강남점", s.guess.store)
    }

    @Test
    fun receiptWithAMobileNumberIsNotACard() {
        val s = of("동네분식\n대표 김영희 010-1234-5678\n사업자 111-22-33333\n김밥 4,000\n합계 4,000\n현금영수증 발행")
        assertTrue("$s", s is Suggestion.Receipt)
    }

    @Test
    fun coupon() {
        val s = of("아메리카노 T\n교환처 별다방\n유효기간 2027.01.31\n모바일 교환권\n주문번호 123456789")
        assertTrue("$s", s is Suggestion.CouponUntil)
        assertEquals(LocalDate.of(2027, 1, 31), (s as Suggestion.CouponUntil).guess.until)
        assertNull("over", of("아메리카노 T\n모바일 교환권\n유효기간 2026.11.30"))
        assertNull("no date", of("아메리카노 T\n모바일 교환권\n유효기간은 뒷면 참조"))
    }

    @Test
    fun businessCard() {
        val s = of("(주)한빛소프트\n홍길동 과장\nM 010-1234-5678\nhong@example.com\n서울 강남구 테헤란로 123")
        assertTrue("$s", s is Suggestion.Card)
        assertEquals("홍길동", (s as Suggestion.Card).contact.extras["name"])
    }

    @Test
    fun paperWithAnIdNumber() {
        assertEquals(Suggestion.Personal(idCard = true), of("주민등록증\n홍길동(洪吉童)\n900101-1234567\n서울특별시 강남구 테헤란로 123\n2020.1.2.\n서울특별시 강남구청장"))
        assertEquals("number misread", Suggestion.Personal(idCard = true), of("자동차운전면허증\n11-90-123456-78\n홍길동\n서울특별시 강남구"))
        val contract = "근로계약서\n" + (1..20).joinToString("\n") { "제${it}조 근로자는 회사의 규칙을 지킨다" } + "\n홍길동 900101-1234567"
        assertEquals(Suggestion.Personal(idCard = false), of(contract))
    }

    @Test
    fun aPaperAboutIdCardsIsNotOne() {
        assertNull(of("준비물\n1. 주민등록증 또는 운전면허증\n2. 사진 2장"))
        assertNull(of("주민등록증을 새로 만들려면 주민센터에 가세요."))
        assertNull(of("운전면허증 갱신 기간이 다가왔어요. 가까운 면허시험장이나 경찰서에서 새로 받으세요."))
    }

    @Test
    fun otherPapersGetNoBigButton() {
        assertNull(of(""))
        assertNull(of("오늘 회의는 3시에 해요. 자료를 준비해 주세요."))
        assertNull("quote", of("견적서\n공급가 1,000,000\n부가세 100,000\n합계 1,100,000\n사업자번호 123-45-67890"))
        assertNull("a sum alone", of("여행 경비\n숙소 200,000\n식비 100,000\n합계 300,000"))
        assertNull("coupon terms in an article", of("쿠폰 제도는 10년 전 시작됐다. 지금까지 많은 사람이 썼다."))
        val poster = "주민 안내문\n관리소장 드림\n문의 010-1234-5678\n" + (1..14).joinToString("\n") { "안내 사항 ${it}번을 꼭 읽어 주세요" }
        assertNull("poster", of(poster))
    }
}
