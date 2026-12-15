package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.Outing
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.ReminderCompletion
import com.peoplehub.core.domain.model.validEndAfter
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** All-time figures for one person. Only timed, single-day outings contribute to [hours]. */
data class PersonStats(
    val total: Int,
    val firstDay: LocalDate,
    val daysSinceFirst: Long,
    val hours: Double?,
    val averageDays: Double,
    val medianDays: Double,
    val longestGap: OutingGap,
    val weekdays: Map<DayOfWeek, Int>,
    val recordMonth: YearMonth,
    val recordCount: Int,
    val groups: Int,
    val companions: List<String>,
    val events: Int,
    val remindersDone: Int,
    val answers: Int,
) {
    val together: Int get() = total - groups
    val peakWeekdayCount: Int = weekdays.values.maxOrNull() ?: 0
    val hasOtherMoments: Boolean get() = events > 0 || remindersDone > 0 || answers > 0
}

/** Excludes future starts. Fewer than two logical outings yield no story. */
fun personStats(
    personId: String,
    outings: List<Outing>,
    events: List<PersonEvent>,
    reminders: List<Reminder>,
    completions: Map<String, ReminderCompletion>,
    answers: List<GameAnswer>,
    zone: ZoneId,
    now: Instant,
): PersonStats? {
    val today = now.atZone(zone).toLocalDate()
    val timeline = outingTimeline(personId, outings, zone, until = now)
    val seen = timeline.outings
    if (seen.size < 2) return null

    val days = seen.map { it.day }
    val intervals = timeline.intervals
    val gaps = intervals.map { it.days }.sorted()
    val record = days.groupingBy { YearMonth.from(it) }.eachCount().maxBy { it.value }
    val timed = seen.mapNotNull { it.elapsedMillis(zone, now) }
    return PersonStats(
        total = seen.size,
        firstDay = days.first(),
        daysSinceFirst = ChronoUnit.DAYS.between(days.first(), today),
        hours = timed.takeIf { it.isNotEmpty() }?.sum()?.div(3_600_000.0),
        averageDays = gaps.average(),
        medianDays = (gaps[(gaps.size - 1) / 2] + gaps[gaps.size / 2]) / 2.0,
        longestGap = intervals.maxBy { it.days },
        weekdays = days.groupingBy { it.dayOfWeek }.eachCount(),
        recordMonth = record.key,
        recordCount = record.value,
        groups = seen.count { it.first.attendees.size > 1 },
        companions = frequentCompanions(seen.map { it.first }, personId),
        events = events.count { it.personId == personId },
        remindersDone = reminders.filter { it.personId == personId }.sumOf { completions[it.id]?.timesDone ?: 0 },
        answers = answers.count { it.personId == personId && it.real != null },
    )
}

private fun frequentCompanions(outings: List<Outing>, personId: String): List<String> =
    outings
        .flatMap { it.attendees }
        .filter { it.personId != personId }
        .groupBy { it.personId }
        .values
        .sortedByDescending { it.size }
        .take(3)
        .map { it.first().fullName }

private fun LogicalOuting.elapsedMillis(zone: ZoneId, now: Instant): Long? {
    if (isTrip) return null
    val end = first.endAt.validEndAfter(first.timestamp) ?: return null
    if (end.atZone(zone).toLocalDate() != day) return null
    return Duration.between(first.timestamp, minOf(end, now)).toMillis()
}
