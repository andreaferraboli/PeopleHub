package com.peoplehub.feature.games.piumeno

import com.peoplehub.feature.games.engine.PiuMenoRules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PiuMenoSwipeTest {
    private val threshold = 100f

    @Test
    fun `right past the threshold is more, left is less, up is indifferent`() {
        assertEquals(PiuMenoRules.MORE, PiuMenoSwipe.answerAt(120f, 10f, threshold))
        assertEquals(PiuMenoRules.LESS, PiuMenoSwipe.answerAt(-101f, -30f, threshold))
        assertEquals(PiuMenoRules.NEUTRAL, PiuMenoSwipe.answerAt(20f, -150f, threshold))
    }

    @Test
    fun `below the threshold, or downwards, the card springs back`() {
        assertNull(PiuMenoSwipe.answerAt(99f, 0f, threshold))
        assertNull(PiuMenoSwipe.answerAt(0f, -60f, threshold))
        assertNull(PiuMenoSwipe.answerAt(0f, 400f, threshold))
        assertNull(PiuMenoSwipe.answerAt(0f, 0f, threshold))
    }

    @Test
    fun `the dominant axis decides a diagonal`() {
        assertEquals(PiuMenoRules.MORE, PiuMenoSwipe.answerAt(130f, -120f, threshold))
        assertEquals(PiuMenoRules.NEUTRAL, PiuMenoSwipe.answerAt(-110f, -140f, threshold))
    }

    @Test
    fun `only the stamp of the leaning direction shows, growing with the drag`() {
        assertEquals(0.5f, PiuMenoSwipe.stampAlpha(PiuMenoRules.MORE, 50f, 0f, threshold))
        assertEquals(0f, PiuMenoSwipe.stampAlpha(PiuMenoRules.LESS, 50f, 0f, threshold))
        assertEquals(1f, PiuMenoSwipe.stampAlpha(PiuMenoRules.NEUTRAL, 0f, -300f, threshold))
        assertEquals(0f, PiuMenoSwipe.stampAlpha(PiuMenoRules.NEUTRAL, 0f, 300f, threshold))
    }

    @Test
    fun `the selector nudge stays below the threshold`() {
        PiuMenoRules.scale.forEach { code ->
            val (x, y) = PiuMenoSwipe.directionOf(code)
            assertNull(PiuMenoSwipe.answerAt(x * threshold * PiuMenoSwipe.NUDGE, y * threshold * PiuMenoSwipe.NUDGE, threshold))
            assertEquals(code, PiuMenoSwipe.leanAt(x, y, threshold)?.code)
        }
    }
}
