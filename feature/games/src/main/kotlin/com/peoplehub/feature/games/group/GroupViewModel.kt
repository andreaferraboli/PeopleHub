package com.peoplehub.feature.games.group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peoplehub.core.domain.group.GroupCard
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupStage
import com.peoplehub.core.domain.group.LobbyGuest
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.PeopleFilter
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.AuthRepository
import com.peoplehub.core.domain.repository.GroupGameRepository
import com.peoplehub.core.domain.usecase.CreateGroupGameUseCase
import com.peoplehub.core.domain.usecase.GetPeopleUseCase
import com.peoplehub.core.domain.usecase.GroupDecision
import com.peoplehub.core.domain.usecase.GroupReview
import com.peoplehub.core.domain.usecase.ImportGroupGameUseCase
import com.peoplehub.core.domain.usecase.PendingLinkedGuestException
import com.peoplehub.core.domain.usecase.ReadGroupResultUseCase
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.deck.DeckSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import javax.inject.Inject
import com.peoplehub.core.domain.group.GroupSetup as GroupSetupState

internal sealed interface GroupStep {
    data class Setup(val draft: GroupSetupState, val people: List<Person>, val maxRounds: Int) : GroupStep

    data class Lobby(val session: GroupSession, val guests: List<LobbyGuest>) : GroupStep

    data class Host(val session: GroupSession, val ended: Boolean = false) : GroupStep

    data class Recap(val review: GroupReview, val people: List<Person>, val importing: Boolean = false) : GroupStep
}

/** One owner session. Only the server can move play to import, and only closing the stories leaves the WebView. */
@HiltViewModel
internal class GroupViewModel
    @Inject
    constructor(
        private val games: GroupGameRepository,
        private val auth: AuthRepository,
        private val createGame: CreateGroupGameUseCase,
        private val readResult: ReadGroupResultUseCase,
        private val importGame: ImportGroupGameUseCase,
        private val getPeople: GetPeopleUseCase,
        private val decks: DeckSource,
        private val clock: Clock,
    ) : ViewModel() {
        private val current = MutableStateFlow<UiState<GroupStep>>(UiState.Loading)
        val state: StateFlow<UiState<GroupStep>> = current.asStateFlow()
        private val step get() = (current.value as? UiState.Success)?.data
        private val cards = mutableMapOf<GameType, List<GroupCard>>()
        private var draft = GroupSetupState()
        private var observer: Job? = null
        private var binding: Job? = null
        private var operation: Job? = null
        private var expiry: Job? = null
        private var preview: Job? = null
        private var prepared: GroupReview? = null

        init {
            retry()
        }

        fun retry() {
            expiry?.cancel()
            val warned = (current.value as? UiState.Error)?.message == EXPIRED
            prepared = null
            transition {
                val recovery = games.recover()
                val session = recovery.session
                when {
                    recovery.expired && !warned -> current.value = UiState.Error(EXPIRED)
                    session != null -> resume(session)
                    else -> {
                        for (game in GroupSetupState.games) cards[game] = decks.groupCards(game)
                        showSetup(draft, getPeople(PeopleFilter(includeBirthdayOnly = false)).first())
                    }
                }
            }
        }

        fun edit(value: GroupSetupState) {
            val setup = step as? GroupStep.Setup ?: return
            showSetup(value, setup.people)
        }

        private fun showSetup(value: GroupSetupState, people: List<Person>) {
            val limit = cards.getValue(value.game).count { value.spicy || !it.spicy }.coerceAtMost(30)
            draft = value.copy(roundCount = value.roundCount.coerceIn(1, limit.coerceAtLeast(1)))
            current.value = UiState.Success(GroupStep.Setup(draft, people, limit))
        }

        fun create() {
            if (step is GroupStep.Setup) transition { resume(createGame(draft, cards.getValue(draft.game))) }
        }

        private suspend fun resume(session: GroupSession) {
            expiry =
                viewModelScope.launch {
                    delay((session.expireAt - clock.millis()).coerceAtLeast(1L))
                    operation?.cancel()
                    fail(EXPIRED)
                    // Hand expired games to the same cleanup used on the next launch.
                    runCatching { withTimeoutOrNull(30_000L) { games.recover() } }
                        .onFailure { if (it is CancellationException) throw it }
                }
            when (games.stage(session).first()) {
                GroupStage.LOBBY -> {
                    current.value = UiState.Success(GroupStep.Lobby(session, emptyList()))
                    observer =
                        guarded {
                            games.guests(session).collect { guests ->
                                current.value = UiState.Success(GroupStep.Lobby(session, guests))
                            }
                        }
                }
                GroupStage.PLAYING -> host(session)
                GroupStage.ENDED -> recap(session)
            }
        }

        fun start() {
            val lobby = step as? GroupStep.Lobby ?: return
            if (lobby.guests.any { it.joined }) host(lobby.session)
        }

        fun cancelLobby() {
            val lobby = step as? GroupStep.Lobby ?: return
            expiry?.cancel()
            transition {
                games.cancelLobby(lobby.session)
                current.value = UiState.Empty
            }
        }

        private fun host(session: GroupSession) {
            observer?.cancel()
            current.value = UiState.Success(GroupStep.Host(session))
            observer =
                guarded {
                    games.stage(session).first { it == GroupStage.ENDED }
                    ended(session)
                }
        }

        private val hostedSession: GroupSession?
            get() = (step as? GroupStep.Host)?.session?.takeIf { auth.currentAccount()?.uid == it.ownerUid }

        fun webFailed(session: GroupSession) {
            if (hostedSession == session) fail()
        }

        fun ready(session: GroupSession, uid: String) {
            if (hostedSession != session) return
            binding?.cancel()
            binding =
                guarded {
                    val bound = withTimeoutOrNull(30_000L) { games.bind(session, uid) }
                    if (hostedSession == session && bound != true) {
                        fail(if (bound == false) HOST_LOST else ERROR)
                    }
                }
        }

        /** Also called by the native listener. A failed prefetch is retried on close without interrupting Wrapped. */
        fun ended(session: GroupSession) {
            if (hostedSession != session || preview?.isActive == true || prepared != null) return
            preview =
                viewModelScope.launch {
                    val review =
                        runCatching { withTimeoutOrNull(30_000L) { readResult(session, decks::groupCards) } }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrNull()
                    if (review != null && hostedSession == session) {
                        prepared = review
                        current.value = UiState.Success(GroupStep.Host(session, ended = true))
                    }
                }
        }

        fun close(session: GroupSession) {
            if (hostedSession != session) return
            transition {
                if (prepared != null || games.stage(session).first() == GroupStage.ENDED) {
                    recap(session)
                } else {
                    expiry?.cancel()
                    current.value = UiState.Empty
                }
            }
        }

        private suspend fun recap(session: GroupSession) {
            val review = prepared ?: readResult(session, decks::groupCards)
            prepared = null
            save(review, null)
        }

        fun continueImport(importing: Boolean = true) {
            val recap = step as? GroupStep.Recap ?: return
            current.value =
                when {
                    !importing -> UiState.Success(recap.copy(importing = false))
                    recap.review.remaining.isEmpty() -> UiState.Empty
                    else -> UiState.Success(recap.copy(importing = true))
                }
        }

        fun decide(decision: GroupDecision) {
            val recap = step as? GroupStep.Recap ?: return
            if (recap.importing) transition { save(recap.review, decision) }
        }

        private suspend fun save(review: GroupReview, decision: GroupDecision?) {
            val people = getPeople(PeopleFilter()).first()
            val liveIds = people.mapTo(mutableSetOf()) { it.id }
            val saved =
                try {
                    importGame(review, liveIds, decision)
                } catch (_: PendingLinkedGuestException) {
                    // A seat is already linked to a live person (e.g. a prior save failed or the
                    // directory caught up): retry saving live links instead of failing generically.
                    importGame(review, liveIds, decision = null)
                }
            if (saved.remaining.isEmpty()) expiry?.cancel()
            val activeSeats =
                saved.final.result.players
                    .mapTo(mutableSetOf()) { it.pid }
            val activeIds =
                saved.links.personIds
                    .filterKeys { it in activeSeats }
                    .values
                    .toSet()
            val available = people.filter { !it.birthdayOnly && it.id !in activeIds }
            current.value = UiState.Success(GroupStep.Recap(saved, available, decision != null && saved.remaining.isNotEmpty()))
        }

        private fun fail(reason: String = ERROR) {
            observer?.cancel()
            binding?.cancel()
            preview?.cancel()
            current.value = UiState.Error(reason)
        }

        private fun transition(block: suspend () -> Unit) {
            observer?.cancel()
            binding?.cancel()
            preview?.cancel()
            operation?.cancel()
            current.value = UiState.Loading
            operation =
                guarded {
                    if (withTimeoutOrNull(90_000L) { block() } == null) fail()
                }
        }

        private fun guarded(block: suspend () -> Unit): Job =
            viewModelScope.launch {
                runCatching { block() }.onFailure { failure ->
                    if (failure is CancellationException || failure !is Exception) throw failure
                    fail()
                }
            }

        companion object {
            const val EXPIRED = "expired"
            const val HOST_LOST = "host_lost"
            private const val ERROR = "game"
        }
    }
