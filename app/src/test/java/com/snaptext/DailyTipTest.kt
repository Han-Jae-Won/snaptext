package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DailyTipTest {
    private val day = LocalDate.of(2026, 12, 25)

    @Test
    fun comesOnceADay() {
        assertTrue(DailyTip.due(Settings(), day))
        val told = Settings(tipDay = day.toString())
        assertFalse(DailyTip.due(told, day))
        assertTrue(DailyTip.due(told, day.plusDays(1)))
        assertFalse(DailyTip.due(Settings(dailyTip = false), day))
    }

    @Test
    fun everyTipIsToldBeforeOneRepeats() {
        var last: DailyTip? = null
        val told = DailyTip.entries.map { DailyTip.next(last, emptySet()).also { last = it } }
        assertEquals(DailyTip.entries, told)
        assertEquals(DailyTip.entries.first(), DailyTip.next(last, emptySet()))
    }

    @Test
    fun usedToolsAreSkipped() {
        assertNotEquals(DailyTip.RECEIPT, DailyTip.next(null, setOf(Tool.RECEIPT)))
        // Every tool is known: only the tips that are not about one are left, and they still go round.
        var last: DailyTip? = null
        repeat(DailyTip.entries.size * 2) {
            val next = DailyTip.next(last, Tool.entries.toSet())
            assertEquals(null, next.tool)
            assertNotEquals(last, next)
            last = next
        }
    }

    @Test
    fun aTipThatIsGoneStartsOver() {
        assertEquals(DailyTip.entries.first(), DailyTip.next(DailyTip.named("REMOVED"), emptySet()))
    }

    @Test
    fun linesFitTheBubble() {
        for (tip in DailyTip.entries) assertTrue("${tip.name}: ${tip.line.length}", tip.line.length <= 70)
    }
}
