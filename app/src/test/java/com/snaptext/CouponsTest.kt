package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class CouponsTest {
    private val today = LocalDate.of(2026, 12, 24)
    private fun until(text: String) = Coupons.read(text, today).until?.toString()

    @Test
    fun readsAGiftCoupon() {
        val guess = Coupons.read("선물하기\n아이스 카페 아메리카노 T\n1234 5678 9012\n교환처 별다방\n유효기간 2027.03.15\n주문번호 88812345", today)
        assertEquals("아이스 카페 아메리카노 T", guess.name)
        assertEquals("2027-03-15", guess.until.toString())
    }

    @Test
    fun findsTheLastDay() {
        assertEquals("2027-03-01", until("발행일 2026.12.01\n유효기간: 2026.12.01 ~ 2027.03.01"))
        assertEquals("2027-01-31", until("유효기간\n2027년 1월 31일"))
        assertEquals("2027-01-31", until("27.01.31까지"))
        assertEquals("2027-01-31", until("사용기한 20270131"))
        assertEquals("2027-01-05", until("1월 5일까지 사용하세요"))
        assertEquals("2027-02-01", until("구매일 2027.12.31\n2027.02.01"))
        assertNull(until("구매일 2026.12.01\n커피 쿠폰"))
        assertNull(until("유효기간\n발행일 2026.12.01"))
    }

    @Test
    fun namesComeFromTheirLabelFirst() {
        assertEquals("치킨 세트", Coupons.read("맛있는 쿠폰집\n상품명: 치킨 세트", today).name)
        assertEquals("", Coupons.read("1234 5678\n유효기간 2027.01.01", today).name)
    }

    @Test
    fun remindsAWeekADayAndOnTheDay() {
        fun coupon(days: Long, used: Boolean = false) = Coupon(days, "쿠폰", today.plusDays(days), used)
        val all = listOf(-1L, 0L, 1L, 2L, 7L, 8L).map { coupon(it) } + coupon(0, used = true).copy(id = 99)
        assertEquals(listOf(0L, 1L, 7L), Coupons.toRemind(all, today).map { it.id })
        assertEquals(listOf(0L, 1L, 2L, 7L, 8L, 99L, -1L), Coupons.sorted(all, today).map { it.id })
        assertEquals(listOf("기한이 지났어요", "오늘까지", "내일까지", "2일 남음"), all.take(4).map { Coupons.status(it, today) })
    }
}
