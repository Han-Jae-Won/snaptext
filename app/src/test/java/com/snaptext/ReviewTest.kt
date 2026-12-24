package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ReviewTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val card = QuizCard("물은 100도에서 끓는다", "100도")

    @Test
    fun missedCardsComeBackTomorrowAndKnownOnesLaterAndLater() {
        val missed = Review.answered(card, false, today)
        assertEquals(today.plusDays(1), missed.due)
        var c = card
        var day = today
        val breaks = List(7) {
            c = Review.answered(c, true, day)
            val next = c.due!!
            (next.toEpochDay() - day.toEpochDay()).also { day = next }
        }
        assertEquals(listOf(3L, 7L, 14L, 30L, 60L, 60L, 60L), breaks)
        assertEquals(0, Review.answered(c, false, day).step)
    }

    @Test
    fun practisingAheadDoesNotMoveTheDay() {
        val missed = Review.answered(card, false, today)
        val again = Review.answered(missed, true, today)
        assertTrue(again.known)
        assertEquals(today.plusDays(1), again.due)
    }

    @Test
    fun newCardsAreDueTheDayAfter() {
        assertFalse(Review.isDue(card, today, today))
        assertTrue(Review.isDue(card, today.minusDays(1), today))
        // Learned before reviews existed.
        assertFalse(Review.isDue(card.copy(known = true), today.minusDays(9), today))
    }

    @Test
    fun remindsOnceADay() {
        val morning = LocalDateTime.of(2026, 12, 24, 8, 0)
        assertEquals(LocalDateTime.of(2026, 12, 24, 9, 0), Reminders.nextRun(morning, 9, ranToday = false))
        assertEquals(LocalDateTime.of(2026, 12, 25, 9, 0), Reminders.nextRun(morning.withHour(9), 9, ranToday = true))
        assertEquals(LocalDateTime.of(2026, 12, 25, 20, 0), Reminders.nextRun(morning.withHour(10), 20, ranToday = true))
        assertEquals(LocalDateTime.of(2026, 12, 25, 9, 0), Reminders.nextRun(morning.withHour(10), 9, ranToday = false))
    }

    @Test
    fun theWidgetGoesThroughAllSentences() {
        val quotes = listOf(3L, 2L, 1L).map { Quote(it, "문장 $it", "", today) }
        fun next(last: Long?, day: LocalDate?) = QuoteWidget.pick(quotes, last, day, today)?.id
        assertEquals(1L, next(null, null))
        assertEquals(2L, next(2L, today))
        assertEquals(3L, next(2L, today.minusDays(1)))
        assertEquals(1L, next(3L, today.minusDays(1)))
        // The one shown today was deleted.
        assertEquals(1L, next(9L, today))
        assertEquals(null, QuoteWidget.pick(emptyList(), 1L, today, today))
    }
}
