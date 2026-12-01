package com.peoplehub.core.domain.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The time range an outing was given in the app's forms: when it started and when it ended, as times
 * of day on the outing's own day.
 *
 * An [end] at or before [start] means the outing ran past midnight and ended the next morning
 * (18:00 -> 07:30 is a night out, not a negative duration). Outings recorded without a range keep the
 * app's implicit noon and no end at all. Across several dates the start is on the first date and the
 * end on the last, and [daySlices] cuts that span into one piece per day.
 */
data class OutingTimes(
    val start: LocalTime,
    val end: LocalTime,
) {
    /** Whether the range ends on the day after it starts. */
    val endsNextDay: Boolean get() = !end.isAfter(start)

    /** The start instant on [day] in [zone]. */
    fun startOn(day: LocalDate, zone: ZoneId): Instant = day.atTime(start).atZone(zone).toInstant()

    /** The end instant for an outing on [day] in [zone]: the next day when [endsNextDay]. */
    fun endOn(day: LocalDate, zone: ZoneId): Instant {
        val endDay = if (endsNextDay) day.plusDays(1) else day
        return endDay.atTime(end).atZone(zone).toInstant()
    }

    /**
     * Splits an outing recorded from [startDate] to [endDate] with this range into one [OutingSlice]
     * per calendar day in [zone] — the multi-day rule shared with the MCP (`docs/firestore-schema.md`).
     *
     * - A single date (`startDate == endDate`) keeps the single-day rule: one slice from [start] to
     *   [end] on that day, the next morning when [endsNextDay].
     * - Across several dates [start] belongs to [startDate] and [end] to [endDate], and each day gets
     *   its own piece of that span: the first day runs from [start] to midnight, the days in between
     *   from midnight to midnight, the last day from midnight to [end]. A last day ending exactly at
     *   00:00 would be empty and is dropped.
     *
     * Midnights are each day's real start of day in [zone] (`atStartOfDay`), so days around a DST
     * change are 23 or 25 hours long instead of drifting. Returns an empty list when the span does not
     * end strictly after it starts (e.g. [endDate] before [startDate]): the caller must refuse it.
     */
    fun daySlices(startDate: LocalDate, endDate: LocalDate, zone: ZoneId): List<OutingSlice> {
        if (startDate == endDate) return listOf(OutingSlice(startDate, startOn(startDate, zone), endOn(startDate, zone)))
        val spanStart = startOn(startDate, zone)
        val spanEnd = endDate.atTime(end).atZone(zone).toInstant()
        if (!spanEnd.isAfter(spanStart)) return emptyList()
        return generateSequence(startDate) { it.plusDays(1) }
            .takeWhile { !it.isAfter(endDate) }
            .mapNotNull { day ->
                val sliceStart = maxOf(spanStart, day.atStartOfDay(zone).toInstant())
                val sliceEnd = minOf(spanEnd, day.plusDays(1).atStartOfDay(zone).toInstant())
                OutingSlice(day, sliceStart, sliceEnd).takeIf { sliceEnd.isAfter(sliceStart) }
            }.toList()
    }

    companion object {
        /** How long a freshly enabled range lasts before the user picks an end. */
        private val DEFAULT_LENGTH: Duration = Duration.ofHours(2)

        /** A new range starting at [start] with the default length. */
        fun startingAt(start: LocalTime): OutingTimes =
            OutingTimes(start.truncatedTo(ChronoUnit.MINUTES), start.plus(DEFAULT_LENGTH).truncatedTo(ChronoUnit.MINUTES))

        /**
         * The range stored on an outing or check-in that starts at [timestamp] and ends at [endAt], read
         * in [zone] to the minute; `null` when it has no end.
         */
        fun of(timestamp: Instant, endAt: Instant?, zone: ZoneId): OutingTimes? =
            endAt?.takeIf { it.isAfter(timestamp) }?.let {
                OutingTimes(
                    start = timestamp.atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES),
                    end = it.atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES),
                )
            }
    }
}

/**
 * One calendar day of an outing: the outing recorded on [day], running from [start] to [end] (always
 * after [start]). See [OutingTimes.daySlices].
 */
data class OutingSlice(
    val day: LocalDate,
    val start: Instant,
    val end: Instant,
)

/**
 * Whether an outing recorded from [startDate] to [endDate] with the optional [times] ends strictly after it
 * starts in [zone]: [endDate] is not before [startDate] and, with a range, [OutingTimes.daySlices] has at
 * least one slice. The rule the record-outing use case enforces, for the forms that disable saving until it
 * holds; check it in the same zone the outing is recorded in.
 */
fun isValidOutingSpan(startDate: LocalDate, endDate: LocalDate, times: OutingTimes?, zone: ZoneId): Boolean =
    !endDate.isBefore(startDate) && (times == null || times.daySlices(startDate, endDate, zone).isNotEmpty())

/** An outing refused because its span does not end strictly after it starts (see [isValidOutingSpan]). */
class InvalidOutingSpanException : IllegalArgumentException("The outing must end after it starts")

/**
 * Whether an outing starting at [start] ends exactly at the following midnight in [zone], i.e. runs to
 * the end of its own day: the cards show that end as "24:00" rather than "00:00 (+1)".
 */
fun endsAtNextMidnight(start: Instant, end: Instant, zone: ZoneId): Boolean =
    end == start.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()

/**
 * Whether an outing from [start] to [end] covers exactly its whole day in [zone] (midnight to the next
 * midnight): the middle days of a multi-day outing, shown as "all day".
 */
fun coversWholeDay(start: Instant, end: Instant, zone: ZoneId): Boolean =
    start == start.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant() && endsAtNextMidnight(start, end, zone)

/** An end instant is only meaningful strictly after its start: anything else reads as "no end". */
fun Instant?.validEndAfter(start: Instant): Instant? = this?.takeIf { it.isAfter(start) }
