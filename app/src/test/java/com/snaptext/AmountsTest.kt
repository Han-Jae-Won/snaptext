package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Test

class AmountsTest {
    @Test
    fun findsItemsAndTotalOnReceipt() {
        val receipt = """
            스냅카페 강남점
            2026-12-20 14:03
            아메리카노 2 4,500 9,000
            카페라떼 1 5,000
            할인 -1,000
            합계 13,000
            카드 13,000
            010-1234-5678
        """.trimIndent()
        val found = Amounts.find(receipt)
        assertEquals(listOf(9000L, 5000L, -1000L, 13000L, 13000L), found.map { it.value })
        assertEquals(
            listOf(AmountKind.ITEM, AmountKind.ITEM, AmountKind.SUMMARY, AmountKind.TOTAL, AmountKind.SUMMARY),
            found.map { it.kind },
        )
    }

    @Test
    fun readsWonSuffixWithoutCommas() {
        assertEquals(listOf(3500L), Amounts.find("김밥 3500원").map { it.value })
    }

    @Test
    fun ignoresSmallNumbersAndCodes() {
        assertEquals(emptyList<Amount>(), Amounts.find("수량 2\n주문번호 12345\n테이블 7"))
    }

    @Test
    fun splitsPerPersonRoundingUp() {
        assertEquals(4340L, Amounts.perPerson(13000, 3))
        assertEquals(13000L, Amounts.perPerson(13000, 1))
        assertEquals("13,000원", Amounts.format(13000))
    }
}
