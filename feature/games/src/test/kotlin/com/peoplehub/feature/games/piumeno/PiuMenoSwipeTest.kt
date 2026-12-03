package com.peoplehub.feature.games.piumeno

import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.ui.SwipeGeometry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The Più/Meno mapping on the shared swipe geometry (one threshold for both axes, no fling). */
class PiuMenoSwipeTest {
    private val threshold = 100f
    private val answers = PiuMenoSwipe.answers

    private fun answerAt(
        dx: Float,
        dy: Float,
    ): String? = SwipeGeometry.armedAt(dx, dy, threshold, threshold)?.let(answers::codeOf)

    private fun stampAlpha(
        code: String,
        dx: Float,
        dy: Float,
    ): Float = SwipeGeometry.stampAlpha(checkNotNull(answers.directionOf(code)), dx, dy, threshold, threshold)

    @Test
    fun `right past the threshold is more, left is less, up is indifferent`() {
        assertEquals(PiuMenoRules.MORE, answerAt(120f, 10f))
        assertEquals(PiuMenoRules.LESS, answerAt(-101f, -30f))
        assertEquals(PiuMenoRules.NEUTRAL, answerAt(20f, -150f))
    }

    @Test
    fun `below the threshold, or downwards, the card springs back`() {
        assertNull(answerAt(99f, 0f))
        assertNull(answerAt(0f, -60f))
        assertNull(answerAt(0f, 400f))
        assertNull(answerAt(0f, 0f))
    }

    @Test
    fun `a fast flick below the threshold does not answer`() {
        val fling = PiuMenoSwipe.flingVelocity.value
        val decide = { dx: Float, dy: Float, vx: Float, vy: Float ->
            SwipeGeometry.decide(dx, dy, vx, vy, threshold, threshold, fling)?.let(answers::codeOf)
        }
        assertNull(decide(40f, 0f, 5000f, 0f))
        assertNull(decide(-40f, 0f, -5000f, 0f))
        assertNull(decide(0f, -40f, 0f, -5000f))
        assertEquals(PiuMenoRules.MORE, decide(120f, 0f, 5000f, 0f))
    }

    @Test
    fun `the dominant axis decides a diagonal`() {
        assertEquals(PiuMenoRules.MORE, answerAt(130f, -120f))
        assertEquals(PiuMenoRules.NEUTRAL, answerAt(-110f, -140f))
    }

    @Test
    fun `only the stamp of the leaning direction shows, growing with the drag`() {
        assertEquals(0.5f, stampAlpha(PiuMenoRules.MORE, 50f, 0f))
        assertEquals(0f, stampAlpha(PiuMenoRules.LESS, 50f, 0f))
        assertEquals(1f, stampAlpha(PiuMenoRules.NEUTRAL, 0f, -300f))
        assertEquals(0f, stampAlpha(PiuMenoRules.NEUTRAL, 0f, 300f))
    }

    @Test
    fun `the selector nudge stays below the threshold`() {
        PiuMenoRules.scale.forEach { code ->
            val (x, y) = SwipeGeometry.unitOf(checkNotNull(answers.directionOf(code)))
            assertNull(answerAt(x * threshold * SwipeGeometry.NUDGE, y * threshold * SwipeGeometry.NUDGE))
            assertEquals(code, SwipeGeometry.leanAt(x, y, threshold, threshold)?.direction?.let(answers::codeOf))
        }
    }
}
