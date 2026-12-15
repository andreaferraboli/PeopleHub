package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.OutingTimes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class OutingGapsTest {
    private val rome = ZoneId.of("Europe/Rome")
    private val first = CheckIn("a", "p", Instant.parse("2026-01-01T22:58:00Z"))

    @Test
    fun `no label for the earliest check-in and calendar days follow the settings zone`() {
        assertTrue(outingGaps(emptyList(), rome).isEmpty())
        assertTrue(outingGaps(listOf(first), rome).isEmpty())
        val second = first.copy(id = "b", timestamp = first.timestamp.plusSeconds(180))
        val history = listOf(second, first)
        assertEquals(mapOf("b" to 1L), outingGaps(history, rome))
        assertEquals(mapOf("b" to 0L), outingGaps(history, ZoneOffset.UTC))
    }

    @Test
    fun `duplicate rows share a gap but simultaneous distinct outings are zero days apart`() {
        val second = first.copy(id = "b", outingId = "shared", timestamp = first.timestamp.plusSeconds(12 * 86400L))
        val history = listOf(second.copy(id = "d", outingId = "other"), second.copy(id = "c"), second, first)
        assertEquals(mapOf("b" to 12L, "c" to 12L, "d" to 0L), outingGaps(history, rome))
    }

    @Test
    fun `multi-day slices across a short DST day stay one calendar day apart`() {
        val day = LocalDate.of(2026, 3, 28)
        val history =
            OutingTimes(LocalTime.of(23, 0), LocalTime.NOON)
                .daySlices(day, day.plusDays(2), rome)
                .mapIndexed { i, slice -> CheckIn("c$i", "p", slice.start, outingId = "o$i", endAt = slice.end) }
        assertEquals(mapOf("c1" to 1L, "c2" to 1L), outingGaps(history.reversed(), rome))
    }
}
