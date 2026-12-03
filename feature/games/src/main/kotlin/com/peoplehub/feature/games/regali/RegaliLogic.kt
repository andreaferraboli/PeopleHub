package com.peoplehub.feature.games.regali

import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.RegaliRules
import com.peoplehub.feature.games.engine.RitualItem
import kotlin.math.abs

/**
 * The pure rules of the "Swipe regali" screen: which way a swipe answers, which cards are still in
 * the stack, which gifts are "safe". Kept apart from the composables so they are unit-tested.
 */
internal object RegaliLogic {
    /**
     * The answer of a released card, or `null` to send it back to the centre.
     *
     * A drag past [thresholdX] sideways answers yes (right) or no (left); a drag past [thresholdUp]
     * upwards, mostly vertical, answers maybe. Below the thresholds a fast fling (at least
     * [flingVelocity] px/s, with velocity [vx]/[vy]) counts the same way.
     */
    fun decide(
        dx: Float,
        dy: Float,
        vx: Float,
        vy: Float,
        thresholdX: Float,
        thresholdUp: Float,
        flingVelocity: Float,
    ): String? =
        byDistance(dx, dy, thresholdX, thresholdUp) ?: byFling(vx, vy, flingVelocity)

    /** The answer the card would give if released now without speed (drives labels and haptics). */
    fun byDistance(
        dx: Float,
        dy: Float,
        thresholdX: Float,
        thresholdUp: Float,
    ): String? {
        val upward = dy < 0f && abs(dy) > abs(dx)
        return when {
            upward && -dy >= thresholdUp -> RegaliRules.MAYBE
            !upward && dx >= thresholdX -> RegaliRules.YES
            !upward && dx <= -thresholdX -> RegaliRules.NO
            else -> null
        }
    }

    /**
     * How visible the stamp of [code] is with the card at ([dx], [dy]): 0..1 of the way to the
     * threshold, and only in the direction the card leans (sideways or mostly upwards).
     */
    fun stampAlpha(
        code: String,
        dx: Float,
        dy: Float,
        thresholdX: Float,
        thresholdUp: Float,
    ): Float {
        if (thresholdX <= 0f || thresholdUp <= 0f) return 0f
        val upward = dy < 0f && abs(dy) > abs(dx)
        val raw =
            when (code) {
                RegaliRules.YES -> if (upward) 0f else dx / thresholdX
                RegaliRules.NO -> if (upward) 0f else -dx / thresholdX
                RegaliRules.MAYBE -> if (upward) -dy / thresholdUp else 0f
                else -> 0f
            }
        return raw.coerceIn(0f, 1f)
    }

    private fun byFling(
        vx: Float,
        vy: Float,
        flingVelocity: Float,
    ): String? {
        val upward = vy < 0f && abs(vy) > abs(vx)
        return when {
            upward && -vy >= flingVelocity -> RegaliRules.MAYBE
            !upward && vx >= flingVelocity -> RegaliRules.YES
            !upward && vx <= -flingVelocity -> RegaliRules.NO
            else -> null
        }
    }

    /**
     * The card indices still to swipe for [player], starting at the current [index], at most
     * [depth] of them: every card for the person, only the ones the person answered for Andrea.
     */
    fun upcoming(
        items: List<RitualItem>,
        player: Player,
        index: Int,
        depth: Int,
    ): List<Int> =
        (index until items.size)
            .asSequence()
            .filter { player == Player.PERSON || isPlayable(items[it]) }
            .take(depth)
            .toList()

    /** The cards that take part in the reveal (answered by the person, not skipped), in order. */
    fun playable(items: List<RitualItem>): List<Int> = items.indices.filter { isPlayable(items[it]) }

    /** The "safe" gifts: both the person and Andrea said yes. */
    fun safe(items: List<RitualItem>): List<Int> =
        items.indices.filter { isPlayable(items[it]) && items[it].real == RegaliRules.YES && items[it].guess == RegaliRules.YES }

    private fun isPlayable(item: RitualItem): Boolean = !item.skipped && item.real != null
}
