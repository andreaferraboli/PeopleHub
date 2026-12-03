package com.peoplehub.feature.games.play

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SaveGateTest {
    private val gate = SaveGate()

    @Test
    fun `a second save of the same match is refused while the first runs`() {
        assertTrue(gate.tryBegin("s1"))
        assertEquals(SaveStatus.SAVING, gate.statusOf("s1"))

        assertFalse(gate.tryBegin("s1"))
    }

    @Test
    fun `a match saved once is never saved again, so its notes are not appended twice`() {
        assertTrue(gate.tryBegin("s1"))
        gate.end("s1", SaveStatus.SAVED)

        assertFalse(gate.tryBegin("s1"))
        assertEquals(SaveStatus.SAVED, gate.statusOf("s1"))
    }

    @Test
    fun `a failed save can be retried, and the retry is marked saving at once`() {
        assertTrue(gate.tryBegin("s1"))
        gate.end("s1", SaveStatus.FAILED)

        assertTrue(gate.tryBegin("s1"))
        assertEquals(SaveStatus.SAVING, gate.statusOf("s1"))
        assertFalse(gate.tryBegin("s1"))
    }

    @Test
    fun `matches are independent - a new match can save while the old one is still saving`() {
        assertTrue(gate.tryBegin("old"))

        assertTrue(gate.tryBegin("new"))
        gate.end("old", SaveStatus.SAVED)

        assertEquals(SaveStatus.SAVING, gate.statusOf("new"))
        assertEquals(SaveStatus.IDLE, gate.statusOf("never"))
    }
}
