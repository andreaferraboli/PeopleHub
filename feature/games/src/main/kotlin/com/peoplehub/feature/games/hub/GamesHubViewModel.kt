package com.peoplehub.feature.games.hub

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.peoplehub.core.domain.model.PeopleFilter
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.GameAnswerRepository
import com.peoplehub.core.domain.usecase.GetPeopleUseCase
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.engine.SessionAnswers
import com.peoplehub.feature.games.navigation.GamesRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.text.Normalizer
import javax.inject.Inject

/**
 * The games hub.
 *
 * @property people the people to pick from (birthday-only entries excluded), filtered by [query].
 * @property selected the person playing, or `null` while choosing.
 * @property knowPercent "vi conoscete al N%" for [selected]; `null` before the first scored game.
 */
data class GamesHubData(
    val people: List<Person>,
    val query: String,
    val selected: Person?,
    val knowPercent: Int?,
)

/** Picks the person to play with and computes how well Andrea knows them from the answers history. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GamesHubViewModel
    @Inject
    constructor(
        private val savedStateHandle: SavedStateHandle,
        getPeople: GetPeopleUseCase,
        private val gameAnswers: GameAnswerRepository,
    ) : ViewModel() {
        private val selectedId: StateFlow<String?> =
            savedStateHandle.getStateFlow(KEY_SELECTED, savedStateHandle.toRoute<GamesRoute>().personId)
        private val query = MutableStateFlow("")

        /** The current search text. */
        val searchQuery: StateFlow<String> = query.asStateFlow()

        private val knowPercent =
            selectedId.flatMapLatest { id ->
                if (id == null) {
                    flowOf(null)
                } else {
                    gameAnswers
                        .observeForPerson(id)
                        .map { SessionAnswers.knowPercent(it) }
                        .catch { emit(null) }
                }
            }

        val state: StateFlow<UiState<GamesHubData>> =
            combine(getPeople(PeopleFilter()), query, selectedId, knowPercent) { everyone, q, id, percent ->
                val selected = id?.let { wanted -> everyone.firstOrNull { it.id == wanted } }
                val playable = everyone.filter { !it.birthdayOnly }
                val ui: UiState<GamesHubData> =
                    if (playable.isEmpty() && selected == null) {
                        UiState.Empty
                    } else {
                        UiState.Success(
                            GamesHubData(
                                people = playable.filter { matches(it, q) },
                                query = q,
                                selected = selected,
                                knowPercent = percent,
                            ),
                        )
                    }
                ui
            }.catch { emit(UiState.Error(it.message ?: "")) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

        /** Updates the search text. */
        fun onQueryChange(value: String) {
            query.value = value
        }

        /** Chooses the person to play with. */
        fun select(personId: String) {
            savedStateHandle[KEY_SELECTED] = personId
        }

        /** Back to the people list. */
        fun clearSelection() {
            savedStateHandle[KEY_SELECTED] = null
        }

        private companion object {
            const val KEY_SELECTED = "selectedPersonId"
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** Every word of [query] appears in the person's name (case and accent insensitive). */
internal fun matches(
    person: Person,
    query: String,
): Boolean {
    val words = fold(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val name = fold(person.fullName)
    return words.all { it in name }
}

private val Diacritics = Regex("\\p{Mn}+")

private fun fold(text: String): String =
    Diacritics.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "").trim()
