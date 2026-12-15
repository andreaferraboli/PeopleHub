package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.CheckIn
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Calendar distance between two consecutive outing starts. */
data class OutingGap(val from: LocalDate, val to: LocalDate) {
    val days: Long = ChronoUnit.DAYS.between(from, to)
}

/** Days since the preceding distinct outing, keyed by check-in id. The first outing has no entry. */
fun outingGaps(history: List<CheckIn>, zone: ZoneId): Map<String, Long> {
    // Each daySlice has its own outing id, including untimed days, so consecutive slices are one day apart.
    val outings =
        history
            .asReversed()
            .sortedBy { it.timestamp }
            .groupBy { it.outingId.ifBlank { it.id } }
            .values
    val gaps = mutableMapOf<String, Long>()
    var previous: LocalDate? = null
    for (rows in outings) {
        val day =
            rows
                .first()
                .timestamp
                .atZone(zone)
                .toLocalDate()
        previous?.let { from ->
            val gap = OutingGap(from, day).days
            rows.forEach { gaps[it.id] = gap }
        }
        previous = day
    }
    return gaps
}
