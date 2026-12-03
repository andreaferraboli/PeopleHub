package com.peoplehub.feature.games.questoquello

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.feature.games.engine.RitualItem
import com.peoplehub.feature.games.engine.RitualPhase
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.engine.TurnOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class QuestoQuelloSequenceTest {
    private fun match() = RitualItem(real = "a", guess = "a", outcome = GameOutcome.MATCH)

    private fun miss() = RitualItem(real = "a", guess = "b", outcome = GameOutcome.MISS)

    private fun skipped() = RitualItem(skipped = true)

    private fun state(vararg items: RitualItem) =
        RitualState(order = TurnOrder.BLOCK, items = items.toList(), phase = RitualPhase.Reveal(0))

    @Test
    fun `playable leaves out the pairs the person skipped`() {
        val s = state(match(), skipped(), miss(), skipped())
        assertEquals(listOf(0, 2), QuestoQuelloSequence.playable(s))
        assertEquals(1, QuestoQuelloSequence.positionOf(listOf(0, 2), 2))
        assertEquals(0, QuestoQuelloSequence.positionOf(listOf(0, 2), 3))
    }

    @Test
    fun `the streak skips the skipped pairs and restarts after a miss`() {
        val s = state(match(), skipped(), match(), miss(), match())
        assertEquals(1, QuestoQuelloSequence.matchStreak(s, 0))
        assertEquals(2, QuestoQuelloSequence.matchStreak(s, 2))
        assertEquals(0, QuestoQuelloSequence.matchStreak(s, 3))
        assertEquals(1, QuestoQuelloSequence.matchStreak(s, 4))
    }

    @Test
    fun `a miss shakes, the first match, every third in a row and the last pair burst`() {
        val s = state(miss(), match(), match(), match(), match(), miss(), match(), match())
        assertEquals(Celebration.SHAKE, QuestoQuelloSequence.celebrationOf(s, 0))
        assertEquals(Celebration.BURST, QuestoQuelloSequence.celebrationOf(s, 1))
        assertEquals(Celebration.HEARTS, QuestoQuelloSequence.celebrationOf(s, 2))
        assertEquals(Celebration.BURST, QuestoQuelloSequence.celebrationOf(s, 3))
        assertEquals(Celebration.HEARTS, QuestoQuelloSequence.celebrationOf(s, 4))
        assertEquals(Celebration.SHAKE, QuestoQuelloSequence.celebrationOf(s, 5))
        assertEquals(Celebration.HEARTS, QuestoQuelloSequence.celebrationOf(s, 6))
        assertEquals(Celebration.BURST, QuestoQuelloSequence.celebrationOf(s, 7))
    }
}
