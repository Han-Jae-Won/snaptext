package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReceiptsTest {
    private val today = LocalDate.of(2026, 12, 23)

    @Test
    fun paidAmountWinsOverTotalBeforeDiscount() {
        val r = Receipts.read(
            """
            [영수증]
            행복마트 강남점
            사업자번호 123-45-67890
            거래일시 2026-12-21 18:32
            우유 2,800
            사과 12,200
            합계 15,000
            할인 -3,000
            결제금액 12,000
            받은금액 20,000
            거스름돈 8,000
            """.trimIndent(),
            today,
        )
        assertEquals(ReceiptGuess(12_000, LocalDate.of(2026, 12, 21), "행복마트 강남점"), r)
    }

    @Test
    fun totalOnTheNextLine() {
        assertEquals(9_500L, Receipts.read("김밥천국\n김밥 4,000\n라면 5,500\n합계\n9,500원\n감사합니다", today).amount)
    }

    @Test
    fun withoutTotalItemsAreAdded() {
        assertEquals(9_500L, Receipts.read("김밥 4,000\n라면 5,500", today).amount)
        assertNull(Receipts.read("오늘 회의는 3시입니다", today).amount)
    }

    @Test
    fun subtotalIsNotTheTotal() {
        assertEquals(13_200L, Receipts.read("Subtotal 12,000\nTax 1,200\nTotal 13,200", today).amount)
    }

    @Test
    fun shortDatesAndDatesThatAreNotThePurchase() {
        assertEquals(LocalDate.of(2026, 12, 3), Receipts.read("판매일 26/12/03 11:20", today).date)
        assertEquals(LocalDate.of(2026, 12, 20), Receipts.read("교환은 2026.12.10까지\n2026.12.20 12:00", today).date)
        // The future, impossible dates, and phone or business numbers.
        assertNull(Receipts.read("유효기간 2027-01-31\n2027.03.02\n26.13.40\n02-123-4567\n123-45-67890", today).date)
    }

    @Test
    fun labelledStoreName() {
        assertEquals("초록약국", Receipts.read("신용카드 매출전표\n가맹점명: 초록약국\n합계 5,000", today).store)
    }
}
