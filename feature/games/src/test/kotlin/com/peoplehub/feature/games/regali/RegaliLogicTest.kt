package com.peoplehub.feature.games.regali

import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.RegaliRules
import com.peoplehub.feature.games.engine.RitualItem
import com.peoplehub.feature.games.ui.SwipeGeometry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RegaliLogicTest {
    private fun decide(
        dx: Float,
        dy: Float,
        vx: Float = 0f,
        vy: Float = 0f,
    ) = SwipeGeometry
        .decide(dx, dy, vx, vy, thresholdX = 100f, thresholdUp = 80f, flingVelocity = 1000f)
        ?.let(RegaliLogic.answers::codeOf)

    @Test
    fun `a drag past the threshold answers by direction`() {
        assertEquals(RegaliRules.YES, decide(dx = 120f, dy = 30f))
        assertEquals(RegaliRules.NO, decide(dx = -120f, dy = -30f))
        assertEquals(RegaliRules.MAYBE, decide(dx = 20f, dy = -90f))
    }

    @Test
    fun `a short drag goes back`() {
        assertNull(decide(dx = 60f, dy = 10f))
        assertNull(decide(dx = -10f, dy = -50f))
        // Downwards is not an answer.
        assertNull(decide(dx = 0f, dy = 300f))
    }

    @Test
    fun `a mostly sideways drag never answers maybe`() {
        assertEquals(RegaliRules.YES, decide(dx = 150f, dy = -120f))
        assertNull(decide(dx = 90f, dy = -85f))
    }

    @Test
    fun `a fast fling answers below the threshold`() {
        assertEquals(RegaliRules.YES, decide(dx = 30f, dy = 0f, vx = 1500f))
        assertEquals(RegaliRules.NO, decide(dx = -30f, dy = 0f, vx = -1200f))
        assertEquals(RegaliRules.MAYBE, decide(dx = 0f, dy = -20f, vx = 200f, vy = -1400f))
        assertNull(decide(dx = 30f, dy = 0f, vx = 600f))
    }

    @Test
    fun `only the stamp of the leaning direction shows`() {
        fun alpha(
            code: String,
            dx: Float,
            dy: Float,
        ) = SwipeGeometry.stampAlpha(checkNotNull(RegaliLogic.answers.directionOf(code)), dx, dy, thresholdX = 100f, thresholdUp = 80f)
        assertEquals(0.5f, alpha(RegaliRules.YES, 50f, 0f))
        assertEquals(0f, alpha(RegaliRules.NO, 50f, 0f))
        assertEquals(1f, alpha(RegaliRules.NO, -300f, 10f))
        assertEquals(0.5f, alpha(RegaliRules.MAYBE, 10f, -40f))
        assertEquals(0f, alpha(RegaliRules.YES, 10f, -40f))
    }

    @Test
    fun `the stack for Andrea leaves out the skipped cards`() {
        val items =
            listOf(
                RitualItem(real = RegaliRules.YES),
                RitualItem(skipped = true),
                RitualItem(real = RegaliRules.NO),
                RitualItem(real = RegaliRules.MAYBE),
                RitualItem(real = RegaliRules.YES),
            )
        assertEquals(listOf(0, 2, 3), RegaliLogic.upcoming(items, Player.ANDREA, index = 0, depth = 3))
        assertEquals(listOf(2, 3, 4), RegaliLogic.upcoming(items, Player.ANDREA, index = 2, depth = 3))
        assertEquals(listOf(4), RegaliLogic.upcoming(items, Player.ANDREA, index = 4, depth = 3))
    }

    @Test
    fun `the stack for the person shows every card`() {
        val items = List(4) { RitualItem() }
        assertEquals(listOf(1, 2, 3), RegaliLogic.upcoming(items, Player.PERSON, index = 1, depth = 3))
    }

    @Test
    fun `safe gifts are the ones with two yes`() {
        val items =
            listOf(
                RitualItem(real = RegaliRules.YES, guess = RegaliRules.YES),
                RitualItem(real = RegaliRules.YES, guess = RegaliRules.MAYBE),
                RitualItem(skipped = true),
                RitualItem(real = RegaliRules.NO, guess = RegaliRules.NO),
                RitualItem(real = RegaliRules.YES, guess = RegaliRules.YES),
            )
        assertEquals(listOf(0, 4), RegaliLogic.safe(items))
        assertEquals(listOf(0, 1, 3, 4), RegaliLogic.playable(items))
    }
}
