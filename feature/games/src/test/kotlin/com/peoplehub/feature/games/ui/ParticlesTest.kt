package com.peoplehub.feature.games.ui

import androidx.compose.ui.geometry.Offset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** The physics of the Compose celebrations, stepped frame by frame on the JVM. */
class ParticlesTest {
    private val height = 2_000f
    private val width = 1_000f
    private val frame = 1f / 60f
    private val screenAir = ConfettiAir.forHeight(height)

    private fun confetti(capacity: Int = 150): ConfettiField {
        val field = ConfettiField(capacity = capacity, colorCount = 7, pieceSize = 24f)
        field.reset(screenAir)
        return field
    }

    private fun shot(
        count: Int,
        y: Float = height,
        angle: Float = -90f,
        speed: Float = 0f,
    ) = ConfettiSpray(x = width / 2f, y = y, angle = angle, spread = 0f, speedMin = speed, speedMax = speed, count = count)

    private fun ConfettiField.run(seconds: Float) {
        repeat((seconds / frame).toInt()) { step(frame) }
    }

    @Test
    fun `a spray fills only the free slots`() {
        val field = confetti()
        assertEquals(150, field.spray(shot(count = 200), Random(1)))
        assertEquals(150, field.aliveCount)
        assertEquals(0, field.spray(shot(count = 5), Random(2)))
    }

    @Test
    fun `a cannon shot climbs most of the screen, then falls back`() {
        val field = confetti(capacity = 1)
        field.spray(shot(count = 1, speed = 3.5f * height), Random(3))
        var highest = height
        repeat(72) {
            field.step(frame)
            highest = minOf(highest, field.y[0])
        }
        assertTrue(highest < height * 0.4f, "climbed to $highest")
        assertTrue(field.vy[0] > 0f, "falling after 1.2 s")
    }

    @Test
    fun `falling paper never goes faster than its terminal speed`() {
        val field = confetti()
        field.spray(shot(count = 150, y = -10 * height, angle = 90f), Random(4))
        field.run(3f)
        val fastest = screenAir.gravity / (screenAir.drag * 0.75f * 0.8f)
        for (i in 0 until field.capacity) {
            assertTrue(field.vy[i] > 0f && field.vy[i] <= fastest * 1.001f, "vy ${field.vy[i]}")
        }
    }

    @Test
    fun `pieces lie on the floor, fade out there and are gone`() {
        val field = confetti()
        field.spray(shot(count = 20, y = 0f, angle = 90f), Random(5))
        while (!field.landed(0)) field.step(frame)
        assertEquals(screenAir.floor, field.y[0])
        val first = field.alpha(0)
        field.step(frame)
        assertTrue(field.alpha(0) < first)
        field.run(8f)
        assertEquals(0, field.aliveCount)
        assertTrue(field.alive.none { it })
    }

    @Test
    fun `no time, no motion`() {
        val field = confetti()
        field.spray(shot(count = 10, speed = height), Random(6))
        val before = field.y.copyOf()
        field.step(0f)
        assertTrue(before.contentEquals(field.y))
        assertEquals(0f, field.elapsed)
    }

    @Test
    fun `the same seed plays the same party`() {
        val a = confetti()
        val b = confetti()
        a.spray(shot(count = 50, speed = height), Random(7))
        b.spray(shot(count = 50, speed = height), Random(7))
        a.run(1f)
        b.run(1f)
        assertTrue(a.x.contentEquals(b.x) && a.y.contentEquals(b.y))
    }

    @Test
    fun `the first wave splits between cannons and burst, within the pool`() {
        val cannons = confettiWave(ConfettiLaunch.Cannons, width, height)
        assertEquals(2, cannons.size)
        val both = confettiWave(ConfettiLaunch(cannons = true, burst = Offset(0.5f, 0.2f)), width, height)
        assertEquals(3, both.size)
        val total = both.sumOf { it.count } + confettiShower(width, height).count
        assertTrue(total <= 150, "total $total")
        assertEquals(width * 0.5f, both.last().x)
    }

    @Test
    fun `a heart blooms with an overshoot and settles`() {
        assertEquals(0f, HeartMotion.bloom(0f))
        val peak = (1..100).maxOf { HeartMotion.bloom(it / 100f) }
        assertTrue(peak > 1.1f, "peak $peak")
        assertEquals(1f, HeartMotion.bloom(1.5f), 0.02f)
    }

    @Test
    fun `it stretches while it shoots up and squashes when it falls back`() {
        assertTrue(HeartMotion.stretch(0.03f) > 0f)
        assertTrue(HeartMotion.stretch(0.3f) < 0f)
        assertEquals(0f, HeartMotion.stretch(3f), 0.001f)
    }

    @Test
    fun `the big heart beats twice in a one-shot and forever in a loop`() {
        assertEquals(1f, HeartMotion.pulse(0.1f, loop = false), 0.001f)
        assertTrue(HeartMotion.pulse(HeartMotion.BEAT_START, loop = false) > 1.1f)
        val third = HeartMotion.BEAT_START + 2 * HeartMotion.BEAT_PERIOD
        assertEquals(1f, HeartMotion.pulse(third, loop = false), 0.001f)
        assertTrue(HeartMotion.pulse(third, loop = true) > 1.1f)
    }

    @Test
    fun `each beat sends one shock ring`() {
        assertEquals(-1f, HeartMotion.shock(0.1f, loop = false))
        assertEquals(0.5f, HeartMotion.shock(HeartMotion.BEAT_START + HeartMotion.SHOCK_SECONDS / 2, loop = false), 0.001f)
        val third = HeartMotion.BEAT_START + 2 * HeartMotion.BEAT_PERIOD + 0.1f
        assertEquals(-1f, HeartMotion.shock(third, loop = false))
        assertTrue(HeartMotion.shock(third, loop = true) in 0f..1f)
    }

    private fun hearts(loop: Boolean) =
        HeartsField(capacity = 48, colorCount = 4).apply {
            reset(HeartsConfig(centerX = 500f, centerY = 500f, radius = 500f, heartSize = 70f, rise = 600f, hearts = 18, loop = loop))
        }

    @Test
    fun `a one-shot sends its hearts up, then ends`() {
        val field = hearts(loop = false)
        val random = Random(8)
        field.step(0.2f, random)
        val i = field.alive.indexOfFirst { it }
        val start = field.y(i)
        field.step(0.5f, random)
        assertTrue(field.y(i) < start, "rises")
        var seconds = 0.7f
        while (!field.finished && seconds < 6f) {
            field.step(frame, random)
            seconds += frame
        }
        assertTrue(field.finished, "finished after $seconds s")
        assertEquals(18, field.emitted)
    }

    @Test
    fun `a loop keeps sending hearts`() {
        val field = hearts(loop = true)
        val random = Random(9)
        repeat(600) { field.step(frame, random) }
        assertFalse(field.finished)
        assertTrue(field.emitted > 18)
        assertTrue(field.aliveCount in 1..field.capacity)
    }

    @Test
    fun `the chevrons light up top to bottom, then rest`() {
        assertTrue(chevronLight(0.1f, 0) > 0f)
        assertEquals(0f, chevronLight(0.1f, 2))
        assertTrue(chevronLight(0.5f, 2) > chevronLight(0.5f, 0))
        for (i in 0 until 3) assertEquals(0f, chevronLight(0.95f, i))
    }
}
