package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class GameHistoryTest {
    private fun answer(
        itemId: String,
        real: String? = "a",
        game: GameType = GameType.QUESTO_QUELLO,
        outcome: GameOutcome? = GameOutcome.MATCH,
    ) = GameAnswer(
        id = itemId,
        personId = "p",
        sessionId = "s",
        game = game,
        itemId = itemId,
        category = "Cibo",
        prompt = "prompt",
        real = real,
        guess = null,
        outcome = outcome,
        fact = null,
        at = 1,
    )

    private val deck = (1..10).map { "qq-$it" }

    /** Every card is guessed, except the 36 questions' activity `q36-11`. */
    private val needsGuess: (String) -> Boolean = { it != "q36-11" }

    @Test
    fun `registered cards are the answered ones of the same game`() {
        val history =
            listOf(
                answer("qq-1"),
                answer("qq-2", real = null),
                answer("qq-3", game = GameType.REGALI),
                // An activity of the 36 questions done without a note is registered too.
                answer("q36-11", real = "", game = GameType.TRENTASEI, outcome = null),
            )

        assertEquals(setOf("qq-1"), GameHistory.playedItemIds(GameType.QUESTO_QUELLO, history, needsGuess = needsGuess))
        assertEquals(setOf("q36-11"), GameHistory.playedItemIds(GameType.TRENTASEI, history, needsGuess = needsGuess))
    }

    @Test
    fun `the answers of the match just saved count before their snapshot arrives`() {
        val played =
            GameHistory.playedItemIds(
                GameType.QUESTO_QUELLO,
                history = listOf(answer("qq-1")),
                pending = listOf(answer("qq-4")),
                needsGuess = needsGuess,
            )

        assertEquals(setOf("qq-1", "qq-4"), played)
        val dealt = GameHistory.deal(deck, played, replay = false, rounds = 20, random = Random(1)) { it }
        assertEquals(8, dealt.size)
        assertTrue(dealt.none { it in played })
    }

    @Test
    fun `a new match deals only new cards and is shorter rather than refilled with registered ones`() {
        val played = deck.take(7).toSet()

        val dealt = GameHistory.deal(deck, played, replay = false, rounds = 5, random = Random(3)) { it }

        assertEquals(setOf("qq-8", "qq-9", "qq-10"), dealt.toSet())
    }

    @Test
    fun `replay puts the registered cards back after the new ones`() {
        val played = deck.take(7).toSet()

        val dealt = GameHistory.deal(deck, played, replay = true, rounds = 5, random = Random(3)) { it }

        assertEquals(5, dealt.size)
        assertEquals(setOf("qq-8", "qq-9", "qq-10"), dealt.take(3).toSet())
        assertTrue(dealt.drop(3).all { it in played })
    }

    @Test
    fun `when everything was played only replay deals cards`() {
        val played = deck.toSet()

        assertTrue(GameHistory.deal(deck, played, replay = false, rounds = 10, random = Random(1)) { it }.isEmpty())
        assertEquals(deck.toSet(), GameHistory.deal(deck, played, replay = true, rounds = 10, random = Random(1)) { it }.toSet())
    }

    @Test
    fun `the pool keeps the deck order, new cards first with replay`() {
        val played = setOf("qq-2", "qq-5")

        assertEquals(deck - played, GameHistory.pool(deck, played, replay = false) { it })
        assertEquals((deck - played) + listOf("qq-2", "qq-5"), GameHistory.pool(deck, played, replay = true) { it })
    }

    @Test
    fun `an answer left without a verdict by an abandoned match does not register the card`() {
        val history =
            listOf(
                // Questo o quello left after the person's turn: answered, never guessed.
                answer("qq-1", outcome = null),
                answer("qq-2", outcome = null).copy(guess = "a"),
                // Andrea ran out of time: a miss, so the card was played.
                answer("qq-3", outcome = GameOutcome.MISS),
                // A 36 questions question answered but left before the verdict, and a done activity.
                answer("q36-01", real = "Mia nonna", game = GameType.TRENTASEI, outcome = null),
                answer("q36-11", real = "", game = GameType.TRENTASEI, outcome = null),
            )

        assertEquals(setOf("qq-3"), GameHistory.playedItemIds(GameType.QUESTO_QUELLO, history, needsGuess = needsGuess))
        assertEquals(setOf("q36-11"), GameHistory.playedItemIds(GameType.TRENTASEI, history, needsGuess = needsGuess))
        val pending = listOf(answer("qq-4", outcome = null))
        assertEquals(setOf("qq-3"), GameHistory.playedItemIds(GameType.QUESTO_QUELLO, history, pending, needsGuess))
    }

    @Test
    fun `a group answer registers the card even without a guess but a missing real never does`() {
        val history =
            listOf(
                answer("qq-1", outcome = null).copy(mode = "group"),
                answer("qq-2", real = null).copy(mode = "group"),
                answer("qq-3", outcome = null),
                answer("qq-4", game = GameType.REGALI).copy(mode = "group"),
            )
        val pending = listOf(answer("qq-5", outcome = null).copy(mode = "group"))

        assertEquals(setOf("qq-1", "qq-5"), GameHistory.playedItemIds(GameType.QUESTO_QUELLO, history, pending, needsGuess))
    }

    @Test
    fun `a card answered again later counts once any of its answers is complete`() {
        val history = listOf(answer("qq-1"), answer("qq-1", outcome = null))

        assertEquals(setOf("qq-1"), GameHistory.playedItemIds(GameType.QUESTO_QUELLO, history, needsGuess = needsGuess))
    }
}
