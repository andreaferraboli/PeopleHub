package com.peoplehub.feature.games.questoquello

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.feature.games.engine.RitualState

/** How a revealed pair is celebrated, chosen so that 10-20 reveals in a row keep a sustainable rhythm. */
internal enum class Celebration {
    /** Full-screen confetti and hearts with a strong haptic (OutcomeCelebration). */
    BURST,

    /** A small burst of hearts on the pair and a light haptic. */
    HEARTS,

    /** The pair shakes. */
    SHAKE,
}

/** Pure helpers for the counters and the reveal rhythm of "Questo o quello". */
internal object QuestoQuelloSequence {
    /** Every this many matches in a row the reveal gets the full-screen celebration. */
    const val STREAK_FOR_BURST: Int = 3

    /** Indices of the pairs the person answered (Andrea's turn and the reveals go through these only). */
    fun playable(state: RitualState): List<Int> =
        state.items.indices.filter { !state.items[it].skipped && state.items[it].real != null }

    /** 0-based position of [index] in [indices], 0 when it is not there. */
    fun positionOf(
        indices: List<Int>,
        index: Int,
    ): Int = indices.indexOf(index).coerceAtLeast(0)

    /** Matches in a row ending at pair [index], counting only the pairs the person answered. */
    fun matchStreak(
        state: RitualState,
        index: Int,
    ): Int {
        var streak = 0
        for (i in playable(state)) {
            if (i > index) break
            streak = if (state.items[i].outcome == GameOutcome.MATCH) streak + 1 else 0
        }
        return streak
    }

    /**
     * The celebration of pair [index]: a miss shakes; a match gets the full-screen burst when it is the
     * first match of the game, every [STREAK_FOR_BURST] matches in a row and on the last pair, and a
     * small burst of hearts otherwise.
     */
    fun celebrationOf(
        state: RitualState,
        index: Int,
    ): Celebration {
        val item = state.items.getOrNull(index) ?: return Celebration.SHAKE
        if (item.outcome != GameOutcome.MATCH) return Celebration.SHAKE
        val pairs = playable(state)
        val firstMatch = pairs.firstOrNull { state.items[it].outcome == GameOutcome.MATCH } == index
        val streak = matchStreak(state, index)
        val last = pairs.lastOrNull() == index
        return if (firstMatch || last || streak % STREAK_FOR_BURST == 0) Celebration.BURST else Celebration.HEARTS
    }
}
