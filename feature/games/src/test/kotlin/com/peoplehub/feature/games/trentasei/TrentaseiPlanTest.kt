package com.peoplehub.feature.games.trentasei

import com.peoplehub.feature.games.deck.DeckParser
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.play.GameSetup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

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
            question(38, TrentaseiPlan.BONUS_SET),
            question(2, 1),
            question(25, 3, activity = true),
            question(1, 1),
            question(12, 2),
            question(26, 3),
            question(37, TrentaseiPlan.BONUS_SET),
        )

    @Test
    fun `cards from the first set are the complete classic deck in question order`() {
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
    fun `questions already done with the person are skipped, from any start set`() {
        val played = setOf("q36-01", "q36-13", "q36-25")

        assertEquals(listOf(2, 12, 26), TrentaseiPlan.cardsFrom(deck, startSet = 1, played = played).map { it.number })
        assertEquals(listOf(26), TrentaseiPlan.cardsFrom(deck, startSet = 3, played = played).map { it.number })
    }

    @Test
    fun `replay deals the questions already done too, still in question order`() {
        val played = setOf("q36-01", "q36-13")

        val cards = TrentaseiPlan.cardsFrom(deck, startSet = 1, played = played, replay = true)

        assertEquals(listOf(1, 2, 12, 13, 25, 26), cards.map { it.number })
    }

    @Test
    fun `when every question from the start set is done nothing is dealt without replay`() {
        val played = setOf("q36-25", "q36-26")

        assertTrue(TrentaseiPlan.cardsFrom(deck, startSet = 3, played = played).isEmpty())
        assertEquals(listOf(25, 26), TrentaseiPlan.cardsFrom(deck, startSet = 3, played = played, replay = true).map { it.number })
    }

    @Test
    fun `the bonus chapter skips played cards unless replay is enabled and never deals classic cards`() {
        val played = setOf("q36-01", "q36-37")
        val bonus = TrentaseiPlan.BONUS_SET

        assertEquals(listOf(38), TrentaseiPlan.cardsFrom(deck, startSet = bonus, played = played).map { it.number })
        assertEquals(listOf(37, 38), TrentaseiPlan.cardsFrom(deck, startSet = bonus, played = played, replay = true).map { it.number })
    }

    @ParameterizedTest
    @ValueSource(strings = ["trentasei.json", "en/trentasei.json"])
    fun `each asset contains 36 classic cards and 24 valid bonus questions`(path: String) {
        val source = File("src/main/assets/games", path).readText(Charsets.UTF_8)
        val deck = DeckParser.parseTrentasei(source).getOrThrow().questions
        val classic = TrentaseiPlan.cardsFrom(deck, startSet = 1)
        val bonus = TrentaseiPlan.cardsFrom(deck, startSet = TrentaseiPlan.BONUS_SET)
        val numbers = (61..84).toList()
        val previousBonus = (37..60).map { "q36-$it" }.toSet()

        assertEquals(numbers.first(), TrentaseiPlan.FIRST_BONUS_NUMBER)
        assertEquals(bonus, TrentaseiPlan.cardsFrom(deck, GameSetup().startSet, previousBonus))

        assertEquals((1..36).toList(), classic.map { it.number })
        assertEquals(numbers, bonus.map { it.number })
        assertEquals(numbers.map { "q36-$it" }, bonus.map { it.id })
        assertTrue(bonus.all { it.kind == TrentaseiQuestion.KIND_GUESS && it.timerSeconds == null })
    }
}
