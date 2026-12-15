package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Outing
import com.peoplehub.core.domain.model.OutingAttendee
import com.peoplehub.core.domain.model.OutingTimes
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.ReminderCompletion
import com.peoplehub.core.domain.model.ReminderDoneEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

class PersonStatsTest {
    private val rome = ZoneId.of("Europe/Rome")
    private val now = Instant.parse("2026-11-01T08:00:00Z")
    private val start = Instant.parse("2026-01-01T22:58:00Z")

    private fun outing(id: String, at: Instant, vararg people: String, end: Instant? = null) =
        Outing(
            id,
            at.atZone(ZoneOffset.UTC).toLocalDate(),
            at,
            null,
            people.map { OutingAttendee(id + it, it, it, it, null) },
            people.map { id + it },
            end,
        )

    private fun stats(outings: List<Outing>, zone: ZoneId = rome) =
        personStats("p", outings, emptyList(), emptyList(), emptyMap(), emptyList(), zone, now)

    @Test
    fun `requires two outings with this person and ignores planned dates`() {
        val first = outing("a", start, "p")
        assertNull(stats(emptyList()))
        assertNull(stats(listOf(first)))
        assertNull(stats(listOf(first, outing("b", start, "other"), outing("c", now.plusSeconds(86400), "p"))))
    }

    @Test
    fun `same day and midnight use the clock zone even when the stored date differs`() {
        val pair = listOf(outing("a", start, "p"), outing("b", start.plusSeconds(180), "p"))
        val utc = requireNotNull(stats(pair, ZoneOffset.UTC))
        assertEquals(0.0, utc.averageDays)
        assertEquals(0.0, utc.medianDays)
        assertEquals(mapOf(DayOfWeek.THURSDAY to 2), utc.weekdays)
        assertNull(utc.hours)
        assertEquals(2, utc.peakWeekdayCount)
        assertEquals(false, utc.hasOtherMoments)
        val local = requireNotNull(stats(pair))
        assertEquals(1.0, local.averageDays)
        assertEquals(1, local.weekdays[DayOfWeek.FRIDAY])
    }

    @Test
    fun `a trip across the 25 hour day counts once and contributes no hours`() {
        val day = LocalDate.of(2026, 10, 24)
        val slices = OutingTimes(LocalTime.NOON, LocalTime.of(1, 30)).daySlices(day, day.plusDays(2), rome)
        val trip = slices.map { outing(it.day.toString(), it.start, "p", "q", end = it.end) }
        assertNull(stats(trip))
        val later =
            day
                .plusDays(6)
                .atTime(10, 0)
                .atZone(rome)
                .toInstant()
        val result = requireNotNull(stats(trip + outing("after", later, "p", end = later.plusSeconds(5400))))
        assertEquals(2, result.total)
        assertEquals(1.5, result.hours)
        assertEquals(6.0, result.medianDays)
        assertEquals(6.0, result.averageDays)
        assertEquals(8L, result.daysSinceFirst)
        assertEquals(1, result.groups)
        assertEquals(mapOf(DayOfWeek.SATURDAY to 1, DayOfWeek.FRIDAY to 1), result.weekdays)
        assertEquals(2, result.recordCount)
        assertEquals(YearMonth.of(2026, 10), result.recordMonth)
    }

    @Test
    fun `sorts gaps for an even median and retains the actual longest interval`() {
        val outings = listOf(0L, 4L, 5L, 40L, 42L).map { outing(it.toString(), start.plusSeconds(it * 86400), "p") }
        val stats = requireNotNull(stats(outings.reversed()))
        assertEquals(10.5, stats.averageDays)
        assertEquals(3.0, stats.medianDays)
        assertEquals(OutingGap(LocalDate.of(2026, 1, 6), LocalDate.of(2026, 2, 10)), stats.longestGap)
        assertEquals(YearMonth.of(2026, 1), stats.recordMonth)
        assertEquals(3, stats.recordCount)
    }

    @Test
    fun `counts attendees linked events actual completions and non-skipped game answers`() {
        val outings =
            listOf(
                outing("a", start, "p", "q", "r"),
                outing("b", start.plusSeconds(1200), "p", "r"),
                outing("c", now.minusSeconds(3600), "p"),
                outing("future", now.plusSeconds(3600), "p"),
            )
        val day = LocalDate.of(2026, 1, 1)
        val reminder = Reminder("r", "p", "Coffee", targetIntervalDays = 1, jitterPercent = 0)
        val completion = ReminderCompletion("r", List(2) { ReminderDoneEntry(day, null) })
        val event = PersonEvent(title = "Party", dateTime = day.atStartOfDay(), personId = "p")
        val answer = GameAnswer("a", "p", "s", GameType.ALBUM, "i", "", "", "hi", null, null, null, 0)
        val result =
            personStats(
                "p",
                outings,
                listOf(event, event.copy(personId = null)),
                listOf(reminder),
                mapOf("r" to completion, "other" to completion.copy(reminderId = "other")),
                listOf(answer, answer.copy(real = null), answer.copy(personId = "q")),
                rome,
                now,
            )
        val stats = requireNotNull(result)
        assertEquals(1, stats.together)
        assertEquals(2, stats.groups)
        assertEquals(listOf("r", "q"), stats.companions)
        assertEquals(1, stats.events)
        assertEquals(2, stats.remindersDone)
        assertEquals(1, stats.answers)
        assertEquals(true, stats.hasOtherMoments)
    }

    @Test
    fun `only elapsed time is counted and later timed outings today are excluded`() {
        val past = outing("past", start, "p", end = start.minusSeconds(1))
        val ongoing = outing("now", now.minusSeconds(5400), "p", end = now.plusSeconds(900))
        val later = outing("later", now.plusSeconds(3600), "p", end = now.plusSeconds(7200))
        val result = requireNotNull(stats(listOf(past, ongoing, later)))
        assertEquals(2, result.total)
        assertEquals(1.5, result.hours)
    }

    @Test
    fun `past history labels drive the story while future meetups keep only their history gap`() {
        val day = LocalDate.of(2026, 9, 30)
        val slices = OutingTimes(LocalTime.NOON, LocalTime.of(13, 30)).daySlices(day, day.plusDays(3), rome)
        val trip = slices.map { outing(it.day.toString(), it.start, "p", end = it.end) }
        val history =
            trip +
                listOf(
                    outing("before", day.minusDays(2).atStartOfDay(rome).toInstant(), "p"),
                    outing("after", day.plusDays(10).atStartOfDay(rome).toInstant(), "p"),
                    outing("future", now.plusSeconds(3600), "p"),
                )
        val labels = outingTimeline("p", history, rome).gapsByCheckIn()
        assertEquals(mapOf("2026-09-30p" to 2L, "afterp" to 10L, "futurep" to 22L), labels)
        val result = requireNotNull(stats(history))
        assertEquals(3, result.total)
        assertEquals((labels - "futurep").values.average(), result.averageDays)
        assertEquals(6.0, result.medianDays)
        assertEquals(YearMonth.of(2026, 9), result.recordMonth)
        assertEquals(2, result.recordCount)
        assertNull(result.hours)
    }

    @Test
    fun `a full day or an ongoing trip never inflates hours`() {
        val today = now.atZone(rome).toLocalDate()
        val midnight = today.atStartOfDay(rome).toInstant()
        val full = outing("full", midnight.minusSeconds(3 * 86400), "p", end = midnight.minusSeconds(2 * 86400))
        val trip =
            listOf(
                outing("today", midnight.plusSeconds(3600), "p", end = midnight.plusSeconds(86400)),
                outing("tomorrow", midnight.plusSeconds(86400), "p", end = midnight.plusSeconds(90000)),
            )
        val result = requireNotNull(stats(trip + full))
        assertEquals(2, result.total)
        assertNull(result.hours)
    }
}
