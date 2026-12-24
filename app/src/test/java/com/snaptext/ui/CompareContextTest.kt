package com.snaptext.ui

import com.snaptext.TextDiff
import org.junit.Assert.assertEquals
import org.junit.Test

class CompareContextTest {
    @Test
    fun aChangeIsShownWithTheTextAroundIt() {
        val before = "하나 둘 셋 넷 다섯 여섯 일곱 여덟 아홉 열 가격은 100원 이고\n끝"
        val after = before.replace("100원", "200원")
        val parts = TextDiff.parts(before, after, TextDiff.compare(before, after).changes)
        assertEquals(listOf("…넷 다섯 여섯 일곱 여덟 아홉 열 가격은 ", "100원", "200원", " 이고 끝"), around(parts, 0).map { it.text })
    }

    @Test
    fun aChangeAtTheStartHasNothingBefore() {
        val parts = TextDiff.parts("가 나나", "다 나나", TextDiff.compare("가 나나", "다 나나").changes)
        assertEquals(listOf("가", "다", " 나나"), around(parts, 0).map { it.text })
    }
}
