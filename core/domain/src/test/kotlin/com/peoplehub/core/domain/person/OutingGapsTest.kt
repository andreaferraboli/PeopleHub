package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.Outing
import com.peoplehub.core.domain.model.OutingAttendee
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
    private val first = outing("a", Instant.parse("2026-01-01T22:58:00Z"))

    private fun outing(id: String, start: Instant, end: Instant? = null, people: List<String> = listOf("p")) =
        Outing(
            id,
            start.atZone(rome).toLocalDate(),
            start,
            null,
            people.map { OutingAttendee("$id-$it", it, it, it, null) },
            people.map { "$id-$it" },
            end,
        )

    private fun gaps(history: List<Outing>, zone: ZoneId = rome) = outingTimeline("p", history, zone).gapsByCheckIn()

    @Test
    fun `no label for the earliest check-in and calendar days follow the device zone`() {
        assertTrue(gaps(emptyList()).isEmpty())
        assertTrue(gaps(listOf(first)).isEmpty())
        val second = outing("b", first.timestamp.plusSeconds(180))
        val history = listOf(second, first)
        assertEquals(mapOf("b-p" to 1L), gaps(history))
        assertEquals(mapOf("b-p" to 0L), gaps(history, ZoneOffset.UTC))
    }

    @Test
    fun `duplicate rows share a gap but simultaneous distinct outings are zero days apart`() {
        val second = outing("b", first.timestamp.plusSeconds(12 * 86400L)).copy(checkInIds = listOf("b", "c"))
        val history = listOf(outing("d", second.timestamp), second, first)
        assertEquals(mapOf("b" to 12L, "c" to 12L, "d-p" to 0L), gaps(history))
    }

    @Test
    fun `multi-day slices across a short DST day only label the first day`() {
        val day = LocalDate.of(2026, 3, 28)
        val trip =
            OutingTimes(LocalTime.of(23, 0), LocalTime.NOON)
                .daySlices(day, day.plusDays(2), rome)
                .mapIndexed { i, slice -> outing("c$i", slice.start, slice.end) }
        val before = outing("before", day.minusDays(12).atStartOfDay(rome).toInstant())
        val after = outing("after", day.plusDays(4).atStartOfDay(rome).toInstant())
        assertTrue(gaps(trip).isEmpty())
        assertEquals(mapOf("c0-p" to 12L, "after-p" to 4L), gaps(listOf(after, before) + trip.reversed()))
    }

    @Test
    fun `joining requires identical participant ids in any order and a continuous boundary`() {
        val midnight = Instant.parse("2026-01-01T23:00:00Z")
        val firstSlice = outing("b", midnight.minusSeconds(3600), midnight, listOf("p", "q"))
        val next = outing("c", midnight, midnight.plusSeconds(3600), listOf("q", "p"))
        assertTrue(gaps(listOf(firstSlice, next)).isEmpty())
        val changed = outing("d", midnight, next.endAt, listOf("p", "r"))
        assertEquals(1L, gaps(listOf(firstSlice, changed))["d-p"])
        assertEquals(1L, gaps(listOf(firstSlice, next.copy(timestamp = midnight.plusSeconds(1))))["c-p"])
        assertEquals(1L, gaps(listOf(firstSlice.copy(endAt = null), next))["c-p"])
    }
}
