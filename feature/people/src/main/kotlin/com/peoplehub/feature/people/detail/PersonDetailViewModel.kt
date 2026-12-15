package com.peoplehub.feature.people.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.CheckInStatus
import com.peoplehub.core.domain.model.CheckInThreshold
import com.peoplehub.core.domain.model.OutingTimes
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.UpcomingBirthday
import com.peoplehub.core.domain.model.isValidOutingSpan
import com.peoplehub.core.domain.person.PersonMatch
import com.peoplehub.core.domain.person.outingGaps
import com.peoplehub.core.domain.person.searchPerson
import com.peoplehub.core.domain.usecase.CheckInPersonUseCase
import com.peoplehub.core.domain.usecase.DeleteCheckInsUseCase
import com.peoplehub.core.domain.usecase.DeletePersonUseCase
import com.peoplehub.core.domain.usecase.GetSettingsUseCase
import com.peoplehub.core.domain.usecase.ObserveCheckInHistoryUseCase
import com.peoplehub.core.domain.usecase.ObservePersonLinksUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.ObserveReminderCompletionsUseCase
import com.peoplehub.core.domain.usecase.RecordMeetupUseCase
import com.peoplehub.core.domain.usecase.UpdateCheckInUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.core.domain.util.DateCalculations
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.people.ExportPersonUseCase
import com.peoplehub.feature.people.ImportPersonUseCase
import com.peoplehub.feature.people.navigation.PersonDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Aggregated detail state for a single person across the Info / Check-in / Related tabs. */
data class PersonDetailData(
    val person: Person,
    val status: CheckInStatus,
    val daysSince: Long?,
    val threshold: CheckInThreshold,
    val isCustomThreshold: Boolean,
    val nextBirthday: UpcomingBirthday?,
    val history: List<CheckIn>,
    val relatedEvents: List<PersonEvent>,
    val reminders: List<Reminder>,
    val zone: ZoneId,
) {
    val gaps: Map<String, Long> = outingGaps(history, zone)
}

@HiltViewModel
class PersonDetailViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val observePerson: ObservePersonUseCase,
        observeHistory: ObserveCheckInHistoryUseCase,
        observeLinks: ObservePersonLinksUseCase,
        getSettings: GetSettingsUseCase,
        observeCompletions: ObserveReminderCompletionsUseCase,
        private val checkInPerson: CheckInPersonUseCase,
        private val recordMeetup: RecordMeetupUseCase,
        private val updateCheckIn: UpdateCheckInUseCase,
        private val deleteCheckIns: DeleteCheckInsUseCase,
        private val upsertPerson: UpsertPersonUseCase,
        private val deletePerson: DeletePersonUseCase,
        private val importPerson: ImportPersonUseCase,
        private val exportPerson: ExportPersonUseCase,
        private val clock: Clock,
    ) : ViewModel() {
        private val personId: String = savedStateHandle.toRoute<PersonDetailRoute>().personId

        private val closedSignal = MutableStateFlow(false)

        /** Emits `true` once the person has been deleted so the screen can navigate back. */
        val closed: StateFlow<Boolean> = closedSignal

        private val importMessageSignal = MutableStateFlow<String?>(null)

        /** A one-shot message describing the outcome of a JSON merge-update, shown via snackbar. */
        val importMessage: StateFlow<String?> = importMessageSignal.asStateFlow()

        private val checkInErrorSignal = MutableStateFlow<Throwable?>(null)

        /**
         * A one-shot failure of a multi-day meetup recording ([onCheckIn]), shown via the same snackbar;
         * the screen turns it into text.
         */
        val checkInError: StateFlow<Throwable?> = checkInErrorSignal.asStateFlow()

        val state: StateFlow<UiState<PersonDetailData>> =
            combine(
                observePerson(personId),
                observeHistory(personId),
                observeLinks(personId),
                getSettings(),
            ) { person, history, (events, reminders), settings ->
                if (person == null) {
                    UiState.Error("Person not found")
                } else {
                    val days = person.lastCheckInAt?.let { DateCalculations.daysSince(it, Instant.now(clock), settings.timeZone) }
                    val threshold = person.checkInThreshold ?: settings.defaultCheckInThreshold
                    UiState.Success(
                        PersonDetailData(
                            person = person,
                            status = CheckInStatus.of(days, threshold),
                            daysSince = days,
                            threshold = threshold,
                            isCustomThreshold = person.checkInThreshold != null,
                            nextBirthday = person.birthday?.let { birthdayOf(person, it) },
                            history = history,
                            relatedEvents = events,
                            reminders = reminders,
                            zone = settings.timeZone,
                        ),
                    )
                }
            }.catch { throwable ->
                emit(UiState.Error(throwable.message ?: "Unexpected error"))
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

        private val query = MutableStateFlow<String?>(null)
        val searchQuery = query.asStateFlow()

        fun onSearchQuery(value: String?) {
            query.value = value
        }

        // Subscribe to the completion log only while the profile search is open.
        val searchResults: StateFlow<UiState<List<PersonMatch>>> =
            combine(state, query, observeCompletions()) { detail, term, completions ->
                val data = (detail as? UiState.Success)?.data
                if (term.isNullOrBlank() || data == null) {
                    UiState.Empty
                } else {
                    UiState.Success(
                        searchPerson(term, data.person, data.history, data.relatedEvents, data.reminders, completions, data.zone),
                    )
                }
            }.flowOn(Dispatchers.Default)
                .catch { emit(UiState.Error(it.message.orEmpty())) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), UiState.Loading)

        /**
         * Records a meetup for this person over the inclusive day range [startDate]..[endDate]. A
         * single day (start == end) is stamped with the current instant when it is today (otherwise
         * back-dated to the start of that day), preserving the original quick "I saw them" behaviour.
         * A range (e.g. a weekend away) records one meetup per day in one action. With [times] a single
         * day starts and ends at those times (the end on the next day when it is at or before the start);
         * across several days the start time is on [startDate], the end time on [endDate], and each day
         * gets its own slice of that span (see [RecordMeetupUseCase]).
         */
        fun onCheckIn(note: String?, startDate: LocalDate, endDate: LocalDate, times: OutingTimes? = null) {
            if (startDate == endDate) {
                val at =
                    times?.startOn(startDate, clock.zone)
                        ?: startDate.takeIf { it != LocalDate.now(clock) }?.atStartOfDay(clock.zone)?.toInstant()
                val endAt = times?.endOn(startDate, clock.zone)
                viewModelScope.launch { checkInPerson(personId, note, at, endAt) }
                return
            }
            viewModelScope.launch {
                recordMeetup(listOf(personId), startDate, endDate, note, times)
                    .onFailure { throwable -> checkInErrorSignal.value = throwable }
            }
        }

        /**
         * Whether a meetup from [startDate] to [endDate] with the optional [times] ends after it starts,
         * checked in the same zone [onCheckIn] records it in: the check-in dialog disables "Log it" until
         * it does.
         */
        fun isCheckInValid(startDate: LocalDate, endDate: LocalDate, times: OutingTimes?): Boolean =
            isValidOutingSpan(startDate, endDate, times, clock.zone)

        fun onCheckInErrorShown() {
            checkInErrorSignal.value = null
        }

        /**
         * Edits an existing [checkIn], replacing its note, day and time range.
         *
         * A changed range rewrites the start and end on [date]. An untouched range keeps the stored
         * moments, moved to [date] with the same time of day and duration. Without a range the end is
         * cleared and, as before, the time-of-day is preserved when the day is unchanged while moving to
         * another day stamps the start of that day in the profile history zone.
         */
        fun onEditCheckIn(checkIn: CheckIn, note: String?, date: LocalDate, times: OutingTimes? = null) {
            val zone = (state.value as? UiState.Success)?.data?.zone ?: clock.zone
            val sameDay = date == checkIn.timestamp.atZone(zone).toLocalDate()
            val stored = OutingTimes.of(checkIn.timestamp, checkIn.endAt, zone)
            val (timestamp, endAt) =
                when {
                    times != null && times != stored -> times.startOn(date, zone) to times.endOn(date, zone)
                    times != null -> {
                        val moved =
                            if (sameDay) {
                                checkIn.timestamp
                            } else {
                                date.atTime(checkIn.timestamp.atZone(zone).toLocalTime()).atZone(zone).toInstant()
                            }
                        moved to checkIn.endAt?.let { moved.plus(Duration.between(checkIn.timestamp, it)) }
                    }
                    sameDay -> checkIn.timestamp to null
                    else -> date.atStartOfDay(zone).toInstant() to null
                }
            viewModelScope.launch {
                updateCheckIn(checkIn.copy(timestamp = timestamp, note = note, endAt = endAt))
            }
        }

        /** Deletes the check-ins identified by [ids] (one tap-to-delete or a batch selection). */
        fun onDeleteCheckIns(ids: List<String>) {
            if (ids.isEmpty()) return
            viewModelScope.launch { deleteCheckIns(personId, ids) }
        }

        /**
         * Appends [phrase] to this person's notes without opening the full edit screen. The phrase is
         * added on a new line after any existing notes; blank input is ignored. The id never changes.
         */
        fun onAppendNote(phrase: String) {
            val trimmed = phrase.trim()
            if (trimmed.isEmpty()) return
            viewModelScope.launch {
                val existing = observePerson(personId).first() ?: return@launch
                val merged =
                    if (existing.notes.isBlank()) trimmed else "${existing.notes.trimEnd()}\n$trimmed"
                upsertPerson(existing.copy(notes = merged))
            }
        }

        fun onDelete() {
            viewModelScope.launch {
                deletePerson(personId)
                closedSignal.value = true
            }
        }

        /**
         * Merges a selected JSON document onto this person — every field present in the file overwrites
         * the stored value, absent fields are kept — and persists the result. The id never changes.
         */
        fun onImportJson(json: String) {
            viewModelScope.launch {
                val existing = observePerson(personId).first()
                if (existing == null) {
                    importMessageSignal.value = "Person not found"
                    return@launch
                }
                importMessageSignal.value =
                    importPerson
                        .previewMerge(json, existing)
                        .mapCatching { importPerson.confirm(it).getOrThrow() }
                        .fold(
                            onSuccess = { "Updated ${it.fullName}" },
                            onFailure = { it.message ?: "Import failed" },
                        )
            }
        }

        fun onImportMessageShown() {
            importMessageSignal.value = null
        }

        /**
         * Serializes [person] together with their full meetup [history] to the importable JSON person
         * schema, ready to be written to a file — so every recorded date is preserved, not just the last.
         */
        fun exportJson(person: Person, history: List<CheckIn>): String = exportPerson(person, history)

        /** Reports the outcome of an export to the user via the shared snackbar channel. */
        fun onExported(success: Boolean, name: String) {
            importMessageSignal.value = if (success) "Exported $name" else "Export failed"
        }

        private fun birthdayOf(person: Person, birthday: LocalDate): UpcomingBirthday {
            val today = LocalDate.now(clock)
            return UpcomingBirthday(
                personId = person.id,
                fullName = person.fullName,
                photoPath = person.photoPath,
                birthday = birthday,
                nextOccurrence = DateCalculations.nextBirthdayOccurrence(birthday, today),
                daysUntil = DateCalculations.daysUntilBirthday(birthday, today),
                turningAge = DateCalculations.ageOnNextBirthday(birthday, today),
            )
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }
