package com.peoplehub.feature.games.trentasei

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.engine.RitualItem
import com.peoplehub.feature.games.engine.RitualPhase
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.engine.TrentaseiRules
import com.peoplehub.feature.games.engine.TurnOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class TrentaseiPlanTest {
    private fun question(
        number: Int,
        set: Int,
        activity: Boolean = false,
    ): TrentaseiQuestion =
        TrentaseiQuestion(
            id = "q36-%02d".format(number),
            number = number,
            set = set,
            kind = if (activity) TrentaseiQuestion.KIND_ACTIVITY else TrentaseiQuestion.KIND_GUESS,
            timerSeconds = if (activity) 240 else null,
            forMale = "Domanda $number per lui",
            forFemale = "Domanda $number per lei",
        )

    private val deck =
        listOf(
            question(13, 2),
            question(2, 1),
            question(25, 3, activity = true),
            question(1, 1),
            question(12, 2),
            question(26, 3),
        )

    @Test
    fun `cards from the first set are the whole deck in question order`() {
        val cards = TrentaseiPlan.cardsFrom(deck, startSet = 1)
        assertEquals(listOf(1, 2, 12, 13, 25, 26), cards.map { it.number })
    }

    @Test
    fun `resuming from a set drops the earlier ones`() {
        assertEquals(listOf(12, 13, 25, 26), TrentaseiPlan.cardsFrom(deck, startSet = 2).map { it.number })
        assertEquals(listOf(25, 26), TrentaseiPlan.cardsFrom(deck, startSet = 3).map { it.number })
    }

    @Test
    fun `a chapter starts at the first card and at every change of set`() {
        val cards = TrentaseiPlan.cardsFrom(deck, startSet = 1)
        val starts = cards.indices.filter { TrentaseiPlan.isChapterStart(cards, it) }
        assertEquals(listOf(0, 2, 4), starts)
        assertFalse(TrentaseiPlan.isChapterStart(cards, cards.size))
    }

    @Test
    fun `a resumed game opens with the chapter of its first set`() {
        val cards = TrentaseiPlan.cardsFrom(deck, startSet = 3)
        assertTrue(TrentaseiPlan.isChapterStart(cards, 0))
        assertFalse(TrentaseiPlan.isChapterStart(cards, 1))
    }

    @Test
    fun `notes block keeps completed answers and non-empty notes in play order`() {
        val cards =
            listOf(
                question(1, 1),
                question(2, 1),
                question(11, 1, activity = true),
                question(22, 2, activity = true),
                question(3, 1),
            )
        val state =
            RitualState(
                order = TurnOrder.PER_CARD,
                items =
                    listOf(
                        RitualItem(real = "Il mare", guess = "La montagna", outcome = GameOutcome.MISS),
                        RitualItem(skipped = true),
                        RitualItem(needsGuess = false, real = ""),
                        RitualItem(needsGuess = false, real = "Ci siamo guardati a lungo"),
                        // Revealed but not judged yet: not complete, left out.
                        RitualItem(real = TrentaseiRules.SPOKEN, guess = "Boh"),
                    ),
                phase = RitualPhase.Finished,
            )

        val block = TrentaseiPlan.notesBlock(cards, state, Gender.FEMALE, LocalDate.of(2026, 12, 3))

        assertEquals(
            "36 domande, 3 dicembre 2026:\n" +
                "1. Domanda 1 per lei: Il mare\n" +
                "22. Domanda 22 per lei: Ci siamo guardati a lungo",
            block,
        )
    }

    @Test
    fun `spoken answers are kept as such`() {
        val cards = listOf(question(4, 1))
        val state =
            RitualState(
                order = TurnOrder.PER_CARD,
                items = listOf(RitualItem(real = TrentaseiRules.SPOKEN, guess = "Il cinema", outcome = GameOutcome.CLOSE)),
                phase = RitualPhase.Finished,
            )

        val block = TrentaseiPlan.notesBlock(cards, state, Gender.MALE, LocalDate.of(2026, 1, 9))

        assertEquals("36 domande, 9 gennaio 2026:\n4. Domanda 4 per lui: ${TrentaseiRules.SPOKEN}", block)
    }

    @Test
    fun `nothing answered means no notes block`() {
        val cards = listOf(question(1, 1), question(11, 1, activity = true))
        val state =
            RitualState(
                order = TurnOrder.PER_CARD,
                items = listOf(RitualItem(skipped = true), RitualItem(needsGuess = false, real = "  ")),
                phase = RitualPhase.Finished,
            )

        assertNull(TrentaseiPlan.notesBlock(cards, state, Gender.MALE, LocalDate.of(2026, 12, 3)))
    }
}
