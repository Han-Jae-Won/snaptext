package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolUseTest {
    private val all = Tool.entries

    @Test
    fun startsWithTheUsualTools() {
        assertEquals(listOf(Tool.CHAT, Tool.TRANSLATE, Tool.REDACT, Tool.SEND_PC, Tool.TABLE, Tool.FILE), ToolUse.front(all, emptyMap()))
    }

    @Test
    fun aHabitComesToTheFrontButOneTryDoesNot() {
        assertEquals(ToolUse.front(all, emptyMap()), ToolUse.front(all, mapOf(Tool.SPEAK to 1)))
        assertEquals(listOf(Tool.CHAT, Tool.TRANSLATE, Tool.SPEAK, Tool.REDACT, Tool.SEND_PC, Tool.FILE), ToolUse.front(all, mapOf(Tool.SPEAK to 2)))
    }

    @Test
    fun theMostUsedOnesWinAndKeepTheirPlaces() {
        val counts = mapOf(Tool.COUPON to 9, Tool.QUIZ to 3, Tool.SPEAK to 5, Tool.NOUNS to 4, Tool.TAGS to 2, Tool.FILE to 6, Tool.TABLE to 7)
        val front = listOf(Tool.SPEAK, Tool.NOUNS, Tool.TABLE, Tool.FILE, Tool.QUIZ, Tool.COUPON)
        assertEquals(front, ToolUse.front(all, counts))
        assertEquals(front, ToolUse.front(all, counts + (Tool.QUIZ to 20)))
    }

    @Test
    fun onlyWhatIsAvailableIsShown() {
        assertEquals(listOf(Tool.SPEAK, Tool.NOUNS), ToolUse.front(listOf(Tool.NOUNS, Tool.SPEAK), mapOf(Tool.COUPON to 9)))
    }
}
