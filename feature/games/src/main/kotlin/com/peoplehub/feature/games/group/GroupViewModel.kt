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
import com.peoplehub.core.domain.usecase.CreateGroupRematchUseCase
import com.peoplehub.core.domain.usecase.GetPeopleUseCase
import com.peoplehub.core.domain.usecase.GroupDecision
import com.peoplehub.core.domain.usecase.GroupReview
import com.peoplehub.core.domain.usecase.ImportGroupGameUseCase
import com.peoplehub.core.domain.usecase.PendingLinkedGuestException
import com.peoplehub.core.domain.usecase.PrepareGroupRematchUseCase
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
    /** [spicyCount] is the number of spicy cards in the chosen deck; [rematch] marks a "play again" setup. */
    data class Setup(
        val draft: GroupSetupState,
        val people: List<Person>,
        val maxRounds: Int,
        val spicyCount: Int = 0,
        val rematch: Boolean = false,
    ) : GroupStep

    /** [unannounced]: a rematch whose guests could not be told to move over, so the host reads them the code. */
    data class Lobby(
        val session: GroupSession,
        val guests: List<LobbyGuest>,
        val unannounced: Boolean = false,
    ) : GroupStep

    data class Host(
        val session: GroupSession,
        val ended: Boolean = false,
        val error: String? = null,
    ) : GroupStep

    data class Recap(val review: GroupReview, val people: List<Person>, val importing: Boolean = false) : GroupStep
}

/**
 * One owner session. Only the server can move play to import, and only closing the stories (or asking
 * for a rematch) leaves the WebView. A rematch imports the finished game first, then reopens the setup
 * with the same group on the same seats and opens the usual lobby. Only the game a rematch starts from
 * has its cleanup paused, until the new game is published on it (or for at most 15 minutes).
 */
@Suppress("TooManyFunctions") // One entry point per native step and bridge call.
@HiltViewModel
internal class GroupViewModel
    @Inject
    constructor(
        private val games: GroupGameRepository,
        private val auth: AuthRepository,
        private val createGame: CreateGroupGameUseCase,
        private val readResult: ReadGroupResultUseCase,
        private val importGame: ImportGroupGameUseCase,
        private val prepareRematch: PrepareGroupRematchUseCase,
        private val createRematch: CreateGroupRematchUseCase,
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
        private var pendingBindUid: String? = null

        /** Set once a rematch is asked for and until its import is complete. */
        private var rematchPending = false

        /** The finished game the current setup is a rematch of. */
        private var rematchOf: GroupSession? = null

        /** The finished game whose cleanup waits for the rematch being set up. */
        private var held: GroupSession? = null

        init {
            retry()
        }

        fun retry() {
            expiry?.cancel()
            val warned = (current.value as? UiState.Error)?.message == EXPIRED
            prepared = null
            rematchPending = false
            rematchOf = null
            holdCleanup(null)
            transition {
                val recovery = games.recover()
                val session = recovery.session
                when {
                    recovery.expired && !warned -> current.value = UiState.Error(EXPIRED)
                    session != null -> resume(session)
                    else -> {
                        for (game in GroupSetupState.games) cards[game] = decks.groupCards(game)
                        val people = getPeople(PeopleFilter(includeBirthdayOnly = false)).first()
                        // A test rematch leaves its bots in the draft: a new game starts without them.
                        val base = if (draft.testBots > 0) draft.copy(guests = emptyList(), testBots = 0) else draft
                        val setup = buildSetup(base, people, cards.getValue(base.game))
                        draft = setup.draft
                        current.value = UiState.Success(setup)
                    }
                }
            }
        }

        fun edit(value: GroupSetupState) {
            val setup = step as? GroupStep.Setup ?: return
            val updated = buildSetup(value, setup.people, cards.getValue(value.game)).copy(rematch = setup.rematch)
            draft = updated.draft
            current.value = UiState.Success(updated)
        }

        fun create() {
            if (step !is GroupStep.Setup) return
            val previous = rematchOf
            transition {
                if (previous == null) {
                    resume(createGame(draft, cards.getValue(draft.game)))
                } else {
                    // The use case releases the old game's cleanup once the announcement has an outcome.
                    val rematch = createRematch(previous, draft, cards.getValue(draft.game))
                    rematchOf = null
                    holdCleanup(null)
                    resume(rematch.session, unannounced = !rematch.announced)
                }
            }
        }

        /**
         * A test game with [bots] bots (played by the web controller) on the first seats, the game, rounds
         * and spicy options of the current draft and an open lobby for a real tester. The draft is kept.
         */
        fun createTest(bots: Int) {
            if (step !is GroupStep.Setup || rematchOf != null) return
            val count = bots.coerceIn(1, GroupSetupState.BOT_LIMIT)
            val test = draft.copy(guests = GroupSetupState.bots(count), openJoin = true, testBots = count)
            transition { resume(createGame(test, cards.getValue(test.game))) }
        }

        private suspend fun resume(session: GroupSession, unannounced: Boolean = false) {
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
                    current.value = UiState.Success(GroupStep.Lobby(session, emptyList(), unannounced))
                    observer =
                        guarded {
                            games.guests(session).collect { guests ->
                                current.value = UiState.Success(GroupStep.Lobby(session, guests, unannounced))
                            }
                        }
                }
                GroupStage.PLAYING -> host(session)
                GroupStage.ENDED -> recap(session)
            }
        }

        fun start() {
            val lobby = step as? GroupStep.Lobby ?: return
            // A test game may start with no human guest: its bots join once the WebView opens.
            if (lobby.session.test || lobby.guests.any { it.joined }) host(lobby.session)
        }

        fun cancelLobby() {
            val lobby = step as? GroupStep.Lobby ?: return
            expiry?.cancel()
            transition {
                games.cancelLobby(lobby.session)
                current.value = UiState.Empty
            }
        }

        private fun host(session: GroupSession, reset: Boolean = true) {
            observer?.cancel()
            if (reset) {
                binding?.cancel()
                pendingBindUid = null
                current.value = UiState.Success(GroupStep.Host(session))
            }
            observer =
                viewModelScope.launch {
                    runCatching {
                        games.stage(session).first { it == GroupStage.ENDED }
                        ended(session)
                    }.onFailure { failure ->
                        if (failure is CancellationException || failure !is Exception) throw failure
                        val active = step as? GroupStep.Host
                        if (active != null && active.session == session) {
                            current.value = UiState.Success(active.copy(error = HOST_SYNC))
                        }
                    }
                }
        }

        private val hosted: GroupStep.Host?
            get() = (step as? GroupStep.Host)?.takeIf { auth.currentAccount()?.uid == it.session.ownerUid }

        private val hostedSession: GroupSession?
            get() = hosted?.session

        fun webFailed(session: GroupSession) {
            if (hostedSession == session) fail()
        }

        fun ready(session: GroupSession, uid: String) {
            val host = hosted?.takeIf { it.session == session } ?: return
            pendingBindUid = uid
            val stageActive = observer?.isActive == true || host.ended
            if (host.error != null && stageActive) {
                current.value = UiState.Success(host.copy(error = null))
            }
            binding?.cancel()
            binding =
                viewModelScope.launch {
                    val outcome =
                        runCatching { withTimeoutOrNull(30_000L) { games.bind(session, uid) } }
                            .onFailure { failure ->
                                if (failure is CancellationException || failure !is Exception) throw failure
                            }
                    val active = hosted?.takeIf { it.session == session } ?: return@launch
                    when (outcome.getOrNull()) {
                        true -> {
                            pendingBindUid = null
                            val stageOk = observer?.isActive == true || active.ended
                            if (active.error != null && stageOk) {
                                current.value = UiState.Success(active.copy(error = null))
                            }
                        }
                        false -> {
                            pendingBindUid = null
                            fail(HOST_LOST)
                        }
                        null -> current.value = UiState.Success(active.copy(error = HOST_SYNC))
                    }
                }
        }

        fun retryHost() {
            val host = step as? GroupStep.Host ?: return
            val session = host.session
            if (hostedSession != session) return
            if (host.error != null) current.value = UiState.Success(host.copy(error = null))
            if (!host.ended && observer?.isActive != true) host(session, reset = false)
            pendingBindUid?.takeIf { binding?.isActive != true }?.let { ready(session, it) }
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
                    val active = step as? GroupStep.Host
                    if (review != null && active != null && hostedSession == session) {
                        prepared = review
                        current.value = UiState.Success(active.copy(ended = true, error = null))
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

        /**
         * "Play again with this group": from the web finale ([session] is the hosted game) it leaves the
         * WebView like close; from the native recap it continues the import first if guests are pending.
         */
        fun rematch(session: GroupSession? = null) {
            if (session != null) {
                if (hostedSession != session) return
                rematchPending = true
                close(session)
                return
            }
            val recap = step as? GroupStep.Recap ?: return
            rematchPending = true
            holdCleanup(recap.review.session)
            if (recap.review.remaining.isEmpty()) {
                transition { openRematch(recap.review) }
            } else {
                current.value = UiState.Success(recap.copy(importing = true))
            }
        }

        private suspend fun openRematch(review: GroupReview) {
            rematchPending = false
            for (game in GroupSetupState.games) if (game !in cards) cards[game] = decks.groupCards(game)
            val people = getPeople(PeopleFilter(includeBirthdayOnly = false)).first()
            val prefilled = prepareRematch(review, people.mapTo(mutableSetOf()) { it.id })
            rematchOf = review.session
            val setup = buildSetup(prefilled, people, cards.getValue(prefilled.game)).copy(rematch = true)
            draft = setup.draft
            current.value = UiState.Success(setup)
        }

        private suspend fun recap(session: GroupSession) {
            // The import may finish (and schedule cleanup) right away: a rematch asked from the web
            // finale still needs the old game. Any other finished game is cleaned as usual.
            if (rematchPending) holdCleanup(session)
            val review = prepared ?: readResult(session, decks::groupCards)
            prepared = null
            save(review, null)
        }

        fun continueImport(importing: Boolean = true) {
            val recap = step as? GroupStep.Recap ?: return
            if (!importing) {
                // Leaving the import also gives up the rematch that was waiting for it.
                rematchPending = false
                holdCleanup(null)
            }
            current.value =
                when {
                    !importing -> UiState.Success(recap.copy(importing = false))
                    recap.review.remaining.isEmpty() -> UiState.Empty
                    else -> UiState.Success(recap.copy(importing = true))
                }
            if (current.value is UiState.Empty) holdCleanup(null)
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
            if (rematchPending && saved.remaining.isEmpty()) {
                openRematch(saved)
                return
            }
            val importing = (decision != null || rematchPending) && saved.remaining.isNotEmpty()
            current.value = UiState.Success(GroupStep.Recap(saved, available, importing))
        }

        /** Holds [session]'s cleanup (null: none), releasing the one held before. */
        private fun holdCleanup(session: GroupSession?) {
            held?.takeIf { it != session }?.let(games::releaseCleanup)
            held = session
            session?.let(games::holdCleanup)
        }

        override fun onCleared() {
            holdCleanup(null)
        }

        private fun fail(reason: String = ERROR) {
            observer?.cancel()
            binding?.cancel()
            preview?.cancel()
            pendingBindUid = null
            current.value = UiState.Error(reason)
        }

        private fun transition(block: suspend () -> Unit) {
            observer?.cancel()
            binding?.cancel()
            preview?.cancel()
            operation?.cancel()
            pendingBindUid = null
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
            const val HOST_SYNC = "host_sync"
            private const val ERROR = "game"
        }
    }

/**
 * Keeps the spicy options consistent (spicy-only implies spicy and needs spicy cards in the deck) and
 * clamps the rounds to the cards those options admit.
 */
private fun buildSetup(
    value: GroupSetupState,
    people: List<Person>,
    deck: List<GroupCard>,
): GroupStep.Setup {
    val spicyCount = deck.count { it.spicy }
    val options = if (value.spicyOnly && (!value.spicy || spicyCount == 0)) value.copy(spicyOnly = false) else value
    val limit = deck.count(options::admits).coerceAtMost(GroupSetupState.ROUND_LIMIT)
    val clamped = options.copy(roundCount = options.roundCount.coerceIn(1, limit.coerceAtLeast(1)))
    return GroupStep.Setup(clamped, people, limit, spicyCount)
}
