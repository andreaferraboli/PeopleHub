package com.peoplehub.feature.games.piumeno

import com.peoplehub.feature.games.engine.PiuMenoRules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PiuMenoRevealPlanTest {
    @Test
    fun `answers sit on the scale less, indifferent, more`() {
        assertEquals(0, PiuMenoRevealPlan.stationOf(PiuMenoRules.LESS))
        assertEquals(1, PiuMenoRevealPlan.stationOf(PiuMenoRules.NEUTRAL))
        assertEquals(2, PiuMenoRevealPlan.stationOf(PiuMenoRules.MORE))
        assertNull(PiuMenoRevealPlan.stationOf(null))
        assertNull(PiuMenoRevealPlan.stationOf("boh"))
    }

    @Test
    fun `distance matches the scoring - 0 match, 1 close, 2 opposite, null without a guess`() {
        assertEquals(0, PiuMenoRevealPlan.distance(PiuMenoRules.MORE, PiuMenoRules.MORE))
        assertEquals(1, PiuMenoRevealPlan.distance(PiuMenoRules.NEUTRAL, PiuMenoRules.LESS))
        assertEquals(2, PiuMenoRevealPlan.distance(PiuMenoRules.LESS, PiuMenoRules.MORE))
        assertNull(PiuMenoRevealPlan.distance(PiuMenoRules.LESS, null))
    }

    @Test
    fun `the hunt ends on the far end, then the target`() {
        assertEquals(listOf(2f, 0f, 2f), PiuMenoRevealPlan.huntPath(target = 2, sweeps = 2))
        assertEquals(listOf(0f, 2f, 0f), PiuMenoRevealPlan.huntPath(target = 0, sweeps = 2))
        assertEquals(listOf(0f, 2f, 0f, 1f), PiuMenoRevealPlan.huntPath(target = 1, sweeps = 3))
        assertEquals(listOf(1f), PiuMenoRevealPlan.huntPath(target = 1, sweeps = 0))
    }

    @Test
    fun `markers meet halfway and the comment lines rotate`() {
        assertEquals(1.5f, PiuMenoRevealPlan.midpoint(1, 2))
        assertEquals(1f, PiuMenoRevealPlan.midpoint(0, 2))
        assertEquals(listOf(0, 1, 2, 0), (0..3).map { PiuMenoRevealPlan.lineOf(it, 3) })
        assertEquals(0, PiuMenoRevealPlan.lineOf(5, 0))
    }
}
