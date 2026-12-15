package com.peoplehub.core.domain.usecase

import app.cash.turbine.test
import com.peoplehub.core.domain.model.EventFilter
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class ObservePersonLinksUseCaseTest {
    @Test
    fun `observes the same profile and refreshes either collection independently`() =
        runTest {
            val events = MutableStateFlow(emptyList<PersonEvent>())
            val reminders = MutableStateFlow(emptyList<Reminder>())
            val getEvents = mockk<GetEventsUseCase>()
            val getReminders = mockk<GetPersonRemindersUseCase>()
            every { getEvents(EventFilter(personId = "p")) } returns events
            every { getReminders("p") } returns reminders

            ObservePersonLinksUseCase(getEvents, getReminders)("p").test {
                assertEquals(PersonLinks(emptyList(), emptyList()), awaitItem())
                events.value = listOf(PersonEvent(title = "Party", dateTime = LocalDateTime.MIN, personId = "p"))
                assertEquals(PersonLinks(events.value, emptyList()), awaitItem())
                reminders.value = listOf(Reminder("r", "p", "Coffee", targetIntervalDays = 1, jitterPercent = 0))
                assertEquals(PersonLinks(events.value, reminders.value), awaitItem())
            }
        }
}
