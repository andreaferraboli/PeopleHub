package com.peoplehub.feature.games.piumeno

import com.peoplehub.feature.games.engine.PiuMenoRules

/**
 * The pure choreography of the Più/Meno reveal on the three-station scale (0 = less, 1 =
 * indifferent, 2 = more): where each marker lands, the way it hunts along the scale before
 * settling, and which line comments the outcome. Kept free of Compose so every rule is unit-tested.
 */
internal object PiuMenoRevealPlan {
    /** Stations on the scale. */
    const val STATIONS: Int = 3

    /** The centre station, where a marker appears before hunting. */
    const val CENTRE: Float = 1f

    /** The station of an answer code (its index in [PiuMenoRules.scale]), `null` for no answer. */
    fun stationOf(code: String?): Int? = code?.let { PiuMenoRules.scale.indexOf(it) }?.takeIf { it >= 0 }

    /** Steps between the two answers: 0 match, 1 close, 2 opposite; `null` when one is missing. */
    fun distance(
        real: String?,
        guess: String?,
    ): Int? {
        val a = stationOf(real) ?: return null
        val b = stationOf(guess) ?: return null
        return kotlin.math.abs(a - b)
    }

    /**
     * The stops of a marker hunting along the scale before it settles on [target]: [sweeps] swings
     * between the two ends, the last one always on the end away from the target (so the final glide
     * never gives the answer away early), then the target itself.
     */
    fun huntPath(
        target: Int,
        sweeps: Int,
    ): List<Float> {
        val last = if (target == 0) STATIONS - 1 else 0
        val ends =
            List(sweeps.coerceAtLeast(0)) { i ->
                // Counting back from the last swing, the ends alternate.
                val fromLast = sweeps - 1 - i
                if (fromLast % 2 == 0) last else STATIONS - 1 - last
            }
        return ends.map(Int::toFloat) + target.toFloat()
    }

    /** Where two markers meet on the scale: halfway between their stations. */
    fun midpoint(
        a: Int,
        b: Int,
    ): Float = (a + b) / 2f

    /** Which of [count] comment lines card [index] gets: it rotates, so consecutive reveals differ. */
    fun lineOf(
        index: Int,
        count: Int,
    ): Int = if (count <= 0) 0 else Math.floorMod(index, count)
}
