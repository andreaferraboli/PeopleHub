package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.Outing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Calendar distance between the starts of two consecutive logical outings. */
data class OutingGap(val from: LocalDate, val to: LocalDate) {
    val days: Long = ChronoUnit.DAYS.between(from, to)
}

/** The first slice identifies a trip in the history. Only standalone outings have a timed duration. */
internal data class LogicalOuting(val first: Outing, val day: LocalDate, val isTrip: Boolean = false)

internal class OutingTimeline(val outings: List<LogicalOuting>) {
    val intervals = outings.zipWithNext { previous, next -> OutingGap(previous.day, next.day) }

    fun gapsByCheckIn(): Map<String, Long> =
        buildMap {
            intervals.forEachIndexed { index, gap ->
                val arrival = outings[index + 1].first
                arrival.checkInIds.forEach { put(it, gap.days) }
            }
        }
}

// Merge before applying the story cutoff, so an ongoing trip never contributes a partial day of hours.
internal fun outingTimeline(personId: String, outings: List<Outing>, zone: ZoneId, until: Instant? = null): OutingTimeline {
    val slices =
        outings
            .filter { outing -> outing.attendees.any { it.personId == personId } }
            .sortedWith(compareBy<Outing> { it.timestamp }.thenBy { it.id })
    val logical = mutableListOf<LogicalOuting>()
    var previous: Outing? = null
    for (slice in slices) {
        val day = slice.timestamp.atZone(zone).toLocalDate()
        // Consecutive daySlices join only at a shared boundary with the same people; untimed days stay separate.
        if (previous != null && previous.continuesWith(slice, day, zone)) {
            logical[logical.lastIndex] = logical.last().copy(isTrip = true)
        } else {
            logical += LogicalOuting(slice, day)
        }
        previous = slice
    }
    return OutingTimeline(if (until == null) logical else logical.takeWhile { it.first.timestamp <= until })
}

private fun Outing.continuesWith(next: Outing, nextDay: LocalDate, zone: ZoneId): Boolean =
    endAt == next.timestamp &&
        timestamp.atZone(zone).toLocalDate().plusDays(1) == nextDay &&
        attendees.map { it.personId }.toSet() == next.attendees.map { it.personId }.toSet()
