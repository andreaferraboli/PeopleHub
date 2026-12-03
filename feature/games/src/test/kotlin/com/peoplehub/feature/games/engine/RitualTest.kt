package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class RitualTest {
    private val exact: Scorer = { _, real, guess -> if (real == guess) GameOutcome.MATCH else GameOutcome.MISS }
    private val judged: Scorer = { _, _, _ -> null }

    @Test
    fun `per card - person answers, andrea guesses, then the reveal, card after card`() {
        var s = Ritual.start(TurnOrder.PER_CARD, listOf(true, true))
        assertEquals(RitualPhase.Shuffle, s.phase)

        s = Ritual.shuffleDone(s)
        assertEquals(RitualPhase.HandOff(Player.PERSON, 0), s.phase)
        s = Ritual.unlock(s)
        assertEquals(RitualPhase.Answer(Player.PERSON, 0), s.phase)
        s = Ritual.answer(s, "piu", exact)
        assertEquals(RitualPhase.HandOff(Player.ANDREA, 0), s.phase)
        s = Ritual.unlock(s)
        s = Ritual.answer(s, "piu", exact)
        assertEquals(RitualPhase.Reveal(0), s.phase)
        assertEquals(GameOutcome.MATCH, s.items[0].outcome)

        s = Ritual.next(s)
        assertEquals(RitualPhase.HandOff(Player.PERSON, 1), s.phase)
        s = Ritual.answer(Ritual.unlock(s), "meno", exact)
        s = Ritual.answer(Ritual.unlock(s), "piu", exact)
        assertEquals(GameOutcome.MISS, s.items[1].outcome)
        s = Ritual.next(s)
        assertEquals(RitualPhase.Finished, s.phase)
        assertEquals(1.0, s.score)
        assertEquals(2, s.scoredCount)
        assertEquals(listOf(0, 1), s.completedIndices)
    }

    @Test
    fun `block - the person answers everything, then andrea, then the reveals in sequence`() {
        var s = Ritual.shuffleDone(Ritual.start(TurnOrder.BLOCK, listOf(true, true, true)))
        assertEquals(RitualPhase.HandOff(Player.PERSON, 0), s.phase)
        s = Ritual.unlock(s)
        s = Ritual.answer(s, "a", exact)
        assertEquals(RitualPhase.Answer(Player.PERSON, 1), s.phase)
        s = Ritual.answer(s, "b", exact)
        s = Ritual.answer(s, "a", exact)
        assertEquals(RitualPhase.HandOff(Player.ANDREA, 0), s.phase)
        s = Ritual.unlock(s)
        s = Ritual.answer(s, "a", exact)
        assertEquals(RitualPhase.Answer(Player.ANDREA, 1), s.phase)
        s = Ritual.answer(s, "a", exact)
        s = Ritual.answer(s, "a", exact)
        assertEquals(RitualPhase.Reveal(0), s.phase)
        s = Ritual.next(Ritual.next(s))
        assertEquals(RitualPhase.Reveal(2), s.phase)
        s = Ritual.next(s)
        assertEquals(RitualPhase.Finished, s.phase)
        assertEquals(2.0, s.score)
    }

    @Test
    fun `block - cards the person skipped are left out of andrea's turn and of the reveals`() {
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(TurnOrder.BLOCK, listOf(true, true, true))))
        s = Ritual.skip(s)
        s = Ritual.answer(s, "a", exact)
        s = Ritual.skip(s)
        assertEquals(RitualPhase.HandOff(Player.ANDREA, 1), s.phase)
        s = Ritual.answer(Ritual.unlock(s), "b", exact)
        assertEquals(RitualPhase.Reveal(1), s.phase)
        s = Ritual.next(s)
        assertEquals(RitualPhase.Finished, s.phase)
        assertEquals(listOf(1), s.completedIndices)
    }

    @Test
    fun `block - all skipped ends the game`() {
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(TurnOrder.BLOCK, listOf(true, true))))
        s = Ritual.skip(Ritual.skip(s))
        assertEquals(RitualPhase.Finished, s.phase)
        assertTrue(s.completedIndices.isEmpty())
    }

    @Test
    fun `andrea running out of time is a miss`() {
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(TurnOrder.BLOCK, listOf(true))))
        s = Ritual.answer(s, "a", exact)
        s = Ritual.skip(Ritual.unlock(s))
        assertEquals(GameOutcome.MISS, s.items[0].outcome)
        assertNull(s.items[0].guess)
        assertEquals(RitualPhase.Reveal(0), s.phase)
    }

    @Test
    fun `free text waits for the person's verdict before moving on`() {
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(TurnOrder.PER_CARD, listOf(true))))
        s = Ritual.answer(s, "Il mare", judged)
        s = Ritual.answer(Ritual.unlock(s), "La montagna", judged)
        assertEquals(RitualPhase.Reveal(0), s.phase)
        assertNull(s.items[0].outcome)
        assertSame(s, Ritual.next(s))
        assertTrue(s.completedIndices.isEmpty())

        s = Ritual.judge(s, GameOutcome.CLOSE)
        assertEquals(0.5, s.score)
        assertEquals(RitualPhase.Finished, Ritual.next(s).phase)
    }

    @Test
    fun `activities skip the hand-off and the guess and are complete without an outcome`() {
        var s = Ritual.shuffleDone(Ritual.start(TurnOrder.PER_CARD, listOf(false, true)))
        assertEquals(RitualPhase.Answer(Player.PERSON, 0), s.phase)
        s = Ritual.answer(s, "nota", judged)
        assertEquals(RitualPhase.HandOff(Player.PERSON, 1), s.phase)
        assertEquals(listOf(0), s.completedIndices)
        assertEquals(0, s.scoredCount)
    }

    @Test
    fun `moves that do not apply leave the state untouched`() {
        val s = Ritual.start(TurnOrder.PER_CARD, listOf(true))
        assertSame(s, Ritual.unlock(s))
        assertSame(s, Ritual.answer(s, "x", exact))
        assertSame(s, Ritual.next(s))
        assertSame(s, Ritual.judge(s, GameOutcome.MATCH))
        val handOff = Ritual.shuffleDone(s)
        assertSame(handOff, Ritual.shuffleDone(handOff))
    }

    @Test
    fun `finishing early keeps what was completed`() {
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(TurnOrder.PER_CARD, listOf(true, true))))
        s = Ritual.answer(Ritual.unlock(Ritual.answer(s, "a", exact)), "a", exact)
        s = Ritual.finish(s)
        assertEquals(RitualPhase.Finished, s.phase)
        assertEquals(listOf(0), s.completedIndices)
    }

    @Test
    fun `a game needs cards`() {
        assertThrows<IllegalArgumentException> { Ritual.start(TurnOrder.BLOCK, emptyList()) }
    }
}
