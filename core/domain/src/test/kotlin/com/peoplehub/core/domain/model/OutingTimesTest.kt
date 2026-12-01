package com.peoplehub.core.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class OutingTimesTest {
    private val rome: ZoneId = ZoneId.of("Europe/Rome")

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant = date.atTime(hour, minute).atZone(rome).toInstant()

    @Test
    fun `a multi-day range runs from the start time on the first date to the end time on the last, one slice per day`() {
        val first = LocalDate.of(2026, 11, 28)
        val last = LocalDate.of(2026, 12, 1)

        val slices = OutingTimes(LocalTime.of(13, 30), LocalTime.of(1, 30)).daySlices(first, last, rome)

        assertEquals(
            listOf(
                OutingSlice(first, at(first, 13, 30), at(first.plusDays(1), 0)),
                OutingSlice(first.plusDays(1), at(first.plusDays(1), 0), at(first.plusDays(2), 0)),
                OutingSlice(first.plusDays(2), at(first.plusDays(2), 0), at(last, 0)),
                OutingSlice(last, at(last, 0), at(last, 1, 30)),
            ),
            slices,
        )
    }

    @Test
    fun `a last day ending exactly at midnight is empty and dropped`() {
        val first = LocalDate.of(2026, 11, 28)
        val last = LocalDate.of(2026, 11, 30)

        val slices = OutingTimes(LocalTime.of(13, 30), LocalTime.MIDNIGHT).daySlices(first, last, rome)

        assertEquals(listOf(first, first.plusDays(1)), slices.map { it.day })
        assertEquals(at(last, 0), slices.last().end)
    }

    @Test
    fun `over two dates an end before the start time still ends on the second date`() {
        val first = LocalDate.of(2026, 11, 28)
        val second = first.plusDays(1)

        val slices = OutingTimes(LocalTime.of(22, 0), LocalTime.of(3, 0)).daySlices(first, second, rome)

        assertEquals(
            listOf(
                OutingSlice(first, at(first, 22), at(second, 0)),
                OutingSlice(second, at(second, 0), at(second, 3)),
            ),
            slices,
        )
    }

    @Test
    fun `a single date keeps the single-day rule, past midnight when the end is at or before the start`() {
        val day = LocalDate.of(2026, 11, 28)
        val night = OutingTimes(LocalTime.of(18, 0), LocalTime.of(7, 30))
        val morning = OutingTimes(LocalTime.of(9, 0), LocalTime.of(11, 30))

        assertEquals(listOf(OutingSlice(day, at(day, 18), at(day.plusDays(1), 7, 30))), night.daySlices(day, day, rome))
        assertEquals(listOf(OutingSlice(day, at(day, 9), at(day, 11, 30))), morning.daySlices(day, day, rome))
    }

    @Test
    fun `a span that does not end after it starts has no slices`() {
        val day = LocalDate.of(2026, 11, 28)
        val times = OutingTimes(LocalTime.of(13, 30), LocalTime.of(1, 30))

        assertTrue(times.daySlices(day, day.minusDays(1), rome).isEmpty())
    }

    @Test
    fun `an outing span is valid only when it ends strictly after it starts`() {
        val day = LocalDate.of(2026, 11, 28)
        val night = OutingTimes(LocalTime.of(18, 0), LocalTime.of(7, 30))
        val afternoon = OutingTimes(LocalTime.of(13, 30), LocalTime.of(1, 30))

        // Without a range any date order that is not reversed is fine.
        assertTrue(isValidOutingSpan(day, day, null, rome))
        assertTrue(isValidOutingSpan(day, day.plusDays(2), null, rome))
        // A single date always has a slice: an end at or before the start is the next morning.
        assertTrue(isValidOutingSpan(day, day, night, rome))
        // Several dates: the start time on the first, the end time on the last.
        assertTrue(isValidOutingSpan(day, day.plusDays(3), afternoon, rome))
        // An end date before the start date is refused, with or without a range.
        assertFalse(isValidOutingSpan(day, day.minusDays(1), null, rome))
        assertFalse(isValidOutingSpan(day, day.minusDays(1), afternoon, rome))
    }

    @Test
    fun `days around a DST change are cut at their real midnights`() {
        // Europe/Rome leaves summer time on 25 Oct 2026: that day lasts 25 hours.
        val first = LocalDate.of(2026, 10, 24)
        val last = LocalDate.of(2026, 10, 26)

        val slices = OutingTimes(LocalTime.of(20, 0), LocalTime.of(10, 0)).daySlices(first, last, rome)

        assertEquals(3, slices.size)
        assertEquals(Duration.ofHours(4), Duration.between(slices[0].start, slices[0].end))
        assertEquals(Duration.ofHours(25), Duration.between(slices[1].start, slices[1].end))
        assertEquals(Duration.ofHours(10), Duration.between(slices[2].start, slices[2].end))
        assertEquals(slices[0].end, slices[1].start)
        assertEquals(slices[1].end, slices[2].start)
    }

    @Test
    fun `slices read back as single-day ranges that end the next midnight or cover the whole day`() {
        val first = LocalDate.of(2026, 11, 28)
        val slices = OutingTimes(LocalTime.of(13, 30), LocalTime.of(1, 30)).daySlices(first, first.plusDays(3), rome)

        val firstRange = OutingTimes.of(slices[0].start, slices[0].end, rome)
        assertEquals(OutingTimes(LocalTime.of(13, 30), LocalTime.MIDNIGHT), firstRange)
        assertEquals(slices[0].end, firstRange?.endOn(slices[0].day, rome))

        val wholeDay = OutingTimes.of(slices[1].start, slices[1].end, rome)
        assertEquals(OutingTimes(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT), wholeDay)
        assertEquals(slices[1].end, wholeDay?.endOn(slices[1].day, rome))

        assertTrue(endsAtNextMidnight(slices[0].start, slices[0].end, rome))
        assertFalse(coversWholeDay(slices[0].start, slices[0].end, rome))
        assertTrue(coversWholeDay(slices[1].start, slices[1].end, rome))
        assertFalse(endsAtNextMidnight(slices[3].start, slices[3].end, rome))
        assertFalse(coversWholeDay(slices[3].start, slices[3].end, rome))
    }
}
