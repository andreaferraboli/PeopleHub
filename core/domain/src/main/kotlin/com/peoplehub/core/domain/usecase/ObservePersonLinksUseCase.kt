package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.model.EventFilter
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/** Records linked to one profile, shared by the detail tabs, search and stories. */
data class PersonLinks(val events: List<PersonEvent>, val reminders: List<Reminder>)

/** Observes the same set of linked events and reminders on every person screen. */
class ObservePersonLinksUseCase
    @Inject
    constructor(
        private val getEvents: GetEventsUseCase,
        private val getReminders: GetPersonRemindersUseCase,
    ) {
        operator fun invoke(personId: String): Flow<PersonLinks> =
            combine(getEvents(EventFilter(personId = personId)), getReminders(personId), ::PersonLinks)
    }
