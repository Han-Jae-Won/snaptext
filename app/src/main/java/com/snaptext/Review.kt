package com.snaptext

import java.time.LocalDate

/** When a quiz card comes back: tomorrow if it was missed, and after longer and longer breaks while it is known. */
object Review {
    private val breaks = longArrayOf(3, 7, 14, 30, 60)

    fun answered(card: QuizCard, known: Boolean, today: LocalDate): QuizCard = when {
        !known -> card.copy(known = false, step = 0, due = today.plusDays(1))
        // Practised before its day: that says little about remembering it, so the day stays.
        card.due != null && card.due > today -> card.copy(known = true)
        else -> card.copy(known = true, step = card.step + 1, due = today.plusDays(breaks[card.step.coerceIn(breaks.indices)]))
    }

    /** A card never answered is due from the day after it was made. */
    fun isDue(card: QuizCard, made: LocalDate, today: LocalDate): Boolean =
        if (card.due != null) card.due <= today else !card.known && made < today

    fun dueCount(deck: QuizDeck, today: LocalDate) = deck.cards.count { isDue(it, deck.date, today) }
}
