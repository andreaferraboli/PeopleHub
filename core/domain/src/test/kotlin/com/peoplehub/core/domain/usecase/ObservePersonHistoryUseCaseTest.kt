package com.peoplehub.core.domain.usecase

import app.cash.turbine.test
import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.Outing
import com.peoplehub.core.domain.model.OutingAttendee
import com.peoplehub.core.domain.repository.CheckInRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class ObservePersonHistoryUseCaseTest {
    @Test
    fun `participant changes refresh the gaps without replacing personal rows`() =
        runTest {
            val boundary = Instant.parse("2026-03-28T23:00:00Z")
            val clock = Clock.fixed(boundary, ZoneId.of("Europe/Rome"))
            val first = CheckIn("a", "p", boundary.minusSeconds(900), outingId = "1", endAt = boundary)
            val second = CheckIn("b", "p", boundary, outingId = "2", endAt = boundary.plusSeconds(900))
            val rows = listOf(second, first)
            val outings = MutableStateFlow(listOf(first.sharedWith("q"), second.sharedWith("q")))
            val repository = mockk<CheckInRepository>()
            every { repository.observeHistory("p") } returns flowOf(rows)
            every { repository.observeOutings() } returns outings

            ObservePersonHistoryUseCase(repository, clock)("p").test {
                assertEquals(PersonHistory(rows, emptyMap()), awaitItem())
                outings.value = listOf(second.sharedWith("r"), first.sharedWith("q"))
                assertEquals(PersonHistory(rows, mapOf("b" to 1L)), awaitItem())
            }
        }

    private fun CheckIn.sharedWith(other: String) =
        Outing(
            id = outingId,
            date = timestamp.atZone(ZoneId.of("Europe/Rome")).toLocalDate(),
            timestamp = timestamp,
            note = null,
            attendees = listOf(OutingAttendee(id, personId, "Ada", "A", null), OutingAttendee(other, other, other, other, null)),
            checkInIds = listOf(id, other),
            endAt = endAt,
        )
}
