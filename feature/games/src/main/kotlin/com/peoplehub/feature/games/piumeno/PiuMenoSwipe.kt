package com.peoplehub.feature.games.piumeno

import com.peoplehub.feature.games.engine.PiuMenoRules
import kotlin.math.abs

/**
 * The pure geometry of the Più/Meno card swipe: right = more, left = less, up = indifferent. A
 * downward drag is never an answer (the card springs back). Distances are in pixels from the
 * card's resting place; `threshold` is how far the card must travel to answer when released.
 */
internal object PiuMenoSwipe {
    /** Share of the threshold the card leans when an option is picked on the selector. */
    const val NUDGE: Float = 0.28f

    /**
     * Where the card leans and how far.
     *
     * @property code the answer of that direction ([PiuMenoRules.MORE], [PiuMenoRules.LESS] or
     * [PiuMenoRules.NEUTRAL]).
     * @property strength 0..1 of the way to the threshold; 1 means a release here answers.
     */
    data class Lean(
        val code: String,
        val strength: Float,
    )

    /** The direction the card leans at ([dx], [dy]), or `null` when it does not lean anywhere. */
    fun leanAt(
        dx: Float,
        dy: Float,
        threshold: Float,
    ): Lean? {
        val up = -dy
        val side = abs(dx)
        return when {
            threshold <= 0f -> null
            side == 0f && up <= 0f -> null
            side >= up -> Lean(if (dx > 0f) PiuMenoRules.MORE else PiuMenoRules.LESS, (side / threshold).coerceAtMost(1f))
            else -> Lean(PiuMenoRules.NEUTRAL, (up / threshold).coerceAtMost(1f))
        }
    }

    /** The answer given by releasing the card at ([dx], [dy]), or `null` if it should spring back. */
    fun answerAt(
        dx: Float,
        dy: Float,
        threshold: Float,
    ): String? = leanAt(dx, dy, threshold)?.takeIf { it.strength >= 1f }?.code

    /** How visible the stamp of [code] is at ([dx], [dy]): 0 unless the card leans that way. */
    fun stampAlpha(
        code: String,
        dx: Float,
        dy: Float,
        threshold: Float,
    ): Float = leanAt(dx, dy, threshold)?.takeIf { it.code == code }?.strength ?: 0f

    /**
     * The direction of [code] as a unit vector (x, y in screen axes): where the card flies when it
     * answers, and where it leans when the option is picked on the selector.
     */
    fun directionOf(code: String): Pair<Float, Float> =
        when (code) {
            PiuMenoRules.MORE -> 1f to 0f
            PiuMenoRules.LESS -> -1f to 0f
            else -> 0f to -1f
        }
}
