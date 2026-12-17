package com.peoplehub.core.data

import com.peoplehub.core.data.group.HOLD_MAX_MILLIS
import com.peoplehub.core.data.group.NEXT_GRACE_MILLIS
import com.peoplehub.core.data.group.cleanupWait
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GroupCleanupTimingTest {
    private val now = 10_000_000L

    @Test
    fun `a finished game without a rematch is cleaned without waiting`() {
        assertEquals(0L, cleanupWait(now, holdUntil = null, nextWrittenAt = null, released = false))
    }

    @Test
    fun `a stored pause survives a restart and is capped at fifteen minutes`() {
        assertEquals(60_000L, cleanupWait(now, holdUntil = now + 60_000L, nextWrittenAt = null, released = false))
        // A wrong phone clock (or a tampered link) cannot keep the old game longer than the cap.
        assertEquals(HOLD_MAX_MILLIS, cleanupWait(now, holdUntil = now + 86_400_000L, nextWrittenAt = null, released = false))
        assertEquals(0L, cleanupWait(now, holdUntil = now - 1L, nextWrittenAt = null, released = false))
    }

    @Test
    fun `a pause released in this process no longer counts`() {
        assertEquals(0L, cleanupWait(now, holdUntil = now + 60_000L, nextWrittenAt = null, released = true))
    }

    @Test
    fun `guests get three minutes after next is published, then cleanup goes on`() {
        assertEquals(NEXT_GRACE_MILLIS - 30_000L, cleanupWait(now, holdUntil = null, nextWrittenAt = now - 30_000L, released = true))
        assertEquals(0L, cleanupWait(now, holdUntil = null, nextWrittenAt = now - NEXT_GRACE_MILLIS, released = false))
        // The longer of the two waits wins.
        assertEquals(120_000L, cleanupWait(now, holdUntil = now + 120_000L, nextWrittenAt = now - 170_000L, released = false))
        assertEquals(HOLD_MAX_MILLIS, cleanupWait(now, holdUntil = null, nextWrittenAt = now + 86_400_000L, released = false))
    }
}
