package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.person.outingTimeline
import com.peoplehub.core.domain.repository.CheckInRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import javax.inject.Inject

/** Personal rows remain individually editable even when several belong to one trip. */
data class PersonHistory(val rows: List<CheckIn>, val gaps: Map<String, Long>)

/** Joins the personal history with the full attendee lists needed to recognise trips. */
class ObservePersonHistoryUseCase
    @Inject
    constructor(
        private val repository: CheckInRepository,
        private val clock: Clock,
    ) {
        operator fun invoke(personId: String): Flow<PersonHistory> =
            combine(repository.observeHistory(personId), repository.observeOutings()) { rows, outings ->
                val gaps = outingTimeline(personId, outings, clock.zone).gapsByCheckIn()
                PersonHistory(rows, buildMap { rows.forEach { row -> gaps[row.id]?.let { put(row.id, it) } } })
            }
    }
