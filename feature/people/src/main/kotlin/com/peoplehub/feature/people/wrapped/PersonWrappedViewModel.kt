package com.peoplehub.feature.people.wrapped

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.peoplehub.core.domain.person.PersonStats
import com.peoplehub.core.domain.person.personStats
import com.peoplehub.core.domain.usecase.GetSettingsUseCase
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObserveOutingsUseCase
import com.peoplehub.core.domain.usecase.ObservePersonLinksUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.ObserveReminderCompletionsUseCase
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.people.navigation.PersonWrappedRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import javax.inject.Inject

internal data class PersonStory(val name: String, val stats: PersonStats)

@HiltViewModel
internal class PersonWrappedViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        observePerson: ObservePersonUseCase,
        observeOutings: ObserveOutingsUseCase,
        observeLinks: ObservePersonLinksUseCase,
        observeCompletions: ObserveReminderCompletionsUseCase,
        observeAnswers: ObserveGameAnswersUseCase,
        getSettings: GetSettingsUseCase,
        clock: Clock,
    ) : ViewModel() {
        private val personId = savedStateHandle.toRoute<PersonWrappedRoute>().personId

        val state: StateFlow<UiState<PersonStory>> =
            combine(
                combine(observePerson(personId), getSettings(), ::Pair),
                observeOutings(),
                observeLinks(personId),
                observeCompletions(),
                observeAnswers(personId),
            ) { (person, settings), outings, (events, reminders), completions, answers ->
                val stats = personStats(personId, outings, events, reminders, completions, answers, settings.timeZone, clock.instant())
                when {
                    person == null -> UiState.Error("")
                    stats == null -> UiState.Empty
                    else -> UiState.Success(PersonStory(person.fullName, stats))
                }
            }.flowOn(Dispatchers.Default)
                .catch { emit(UiState.Error(it.message.orEmpty())) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), UiState.Loading)
    }
