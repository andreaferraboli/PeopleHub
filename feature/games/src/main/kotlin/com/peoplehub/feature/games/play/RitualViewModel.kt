package com.peoplehub.feature.games.play

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameFact
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.core.domain.util.GameHistory
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.engine.GameRecap
import com.peoplehub.feature.games.engine.GameRules
import com.peoplehub.feature.games.engine.Recap
import com.peoplehub.feature.games.engine.Ritual
import com.peoplehub.feature.games.engine.RitualPhase
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.engine.SessionAnswers
import com.peoplehub.feature.games.navigation.GamePlayRoute
import com.peoplehub.feature.games.trentasei.TrentaseiPlan
import com.peoplehub.feature.games.ui.SpicyMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.time.Clock
import java.util.UUID
import kotlin.random.Random

/** Where a game screen is: choosing the options, playing, or on the final score. */
enum class GameStage { SETUP, PLAYING, FINISHED }

/**
 * The options of a game before it starts.
 *
 * @property categories every category of the deck (after the spicy filter), in deck order.
 * @property selectedCategories the chosen ones; empty means all.
 * @property available how many cards the game would deal with the current choice: only new ones,
 * unless [replayPlayed] is on.
 * @property startSet the 36 questions' starting set (1..3 for classic, 4 for Off Script); unused by the other games.
 * @property replayPlayed "play the ones already done again": the cards already registered for this
 * person come back too, so the person can change an answer. The shuffled games deal them after the
 * new ones; the 36 questions keep question order, so they come back in their place among the new ones.
 * @property newCount how many cards of the current choice are not registered for the person.
 * @property playedCount how many cards of the current choice are registered for the person (answered
 * to the end, see [GameHistory]).
 * @property spicy whether spicy cards may be dealt (remembered on the person as `spicyEnabled`).
 * @property spicyOnly only spicy cards are dealt; meaningful only with [spicy] on, and only for this
 * setup (not remembered on the person).
 * @property spicyTotal how many spicy cards the whole deck has: with none, "only spicy" is not offered.
 */
data class GameSetup(
    val categories: List<String> = emptyList(),
    val selectedCategories: Set<String> = emptySet(),
    val rounds: Int = 10,
    val roundOptions: List<Int> = listOf(10, 15, 20),
    val spicy: Boolean = false,
    val spicyOnly: Boolean = false,
    val spicyTotal: Int = 0,
    val available: Int = 0,
    val startSet: Int = TrentaseiPlan.BONUS_SET,
    val replayPlayed: Boolean = false,
    val newCount: Int = 0,
    val playedCount: Int = 0,
) {
    /** The spicy choice shown in the setup. */
    val spicyMode: SpicyMode get() = SpicyMode.of(spicy, spicyOnly)

    /** Whether a game can start with these options. */
    val canStart: Boolean get() = available > 0

    /** Every card of the current choice was already played with this person. */
    val allPlayed: Boolean get() = newCount == 0 && playedCount > 0
}

/**
 * What the back gesture and the close button do.
 * - [EXIT]: close the screen.
 * - [CONFIRM]: ask first ("leave the game?"), because a game is in progress or its save failed.
 * - [WAIT]: nothing, while the game is being saved.
 */
enum class BackAction { EXIT, CONFIRM, WAIT }

/** Where "leave and save" is: not asked, saving before closing, or the save failed (retry or leave anyway). */
enum class ExitStatus { NONE, LEAVING, FAILED }

/** A one-off message for the user. */
enum class GameNotice { PERSON_NOT_SAVED, }

/**
 * The outcome of a finished game, for the end screen.
 *
 * @property percent the share of points over the judged cards (0..100).
 * @property facts the new facts about the person, from the cards as they were played (shown in the
 * language of play; the interests get the Italian text saved with each answer).
 * @property answered how many cards have a saved result.
 * @property recap the judged cards grouped by outcome (matched, close, missed), with readable answers.
 */
data class GameResult(
    val percent: Int,
    val score: Double,
    val scoredCount: Int,
    val answered: Int,
    val facts: List<GameFact>,
    val save: SaveStatus,
    val recap: GameRecap = GameRecap(),
)

/**
 * Everything a game screen renders.
 *
 * @property cards the cards in play, aligned with `ritual.items` (empty during setup).
 */
data class GameScreenData<C>(
    val person: Person,
    val stage: GameStage,
    val setup: GameSetup,
    val cards: List<C>,
    val ritual: RitualState?,
    val result: GameResult?,
)

/**
 * The shared ViewModel of the four games: it loads the person, their game history and the deck, owns
 * the [Ritual] state machine and saves the session at the end (or when leaving mid-game) with
 * [SaveGameSessionUseCase]. A new match deals only the cards not registered for the person yet
 * ([GameHistory]: answered to the end), unless the setup's "play again the ones already done" is on.
 * A save outlives the screen ([NonCancellable]) and runs at most once at a time per match ([SaveGate]).
 * Each game subclasses it with its [GameRules] and its deck.
 *
 * The person id comes from [GamePlayRoute].
 */
abstract class RitualViewModel<C>(
    savedStateHandle: SavedStateHandle,
    protected val rules: GameRules<C>,
    private val observePerson: ObservePersonUseCase,
    private val upsertPerson: UpsertPersonUseCase,
    private val saveGameSession: SaveGameSessionUseCase,
    private val observeGameAnswers: ObserveGameAnswersUseCase,
    private val clock: Clock,
) : ViewModel() {
    /** The person playing with Andrea. */
    val personId: String = savedStateHandle.toRoute<GamePlayRoute>().personId

    /** Random source of the shuffles (overridable in tests). */
    protected open val random: Random = Random.Default

    /** Round counts offered in the setup. */
    protected open val roundOptions: List<Int> = listOf(10, 15, 20)

    /**
     * Loads the whole deck of the game: the cards in the app's language, which are played and shown
     * (reveals, recap), and the Italian ones with the same ids, which are what gets saved.
     */
    protected abstract suspend fun loadCards(): Result<LocalizedDeck<List<C>>>

    /** The category used for the setup filter. */
    protected abstract fun categoryOf(card: C): String

    /** Whether the card is shown only to people with `spicyEnabled`. */
    protected abstract fun isSpicy(card: C): Boolean

    /**
     * The cards of a new game: the deck without spicy cards (unless enabled), restricted to the
     * selected categories, without the [played] ones (unless [GameSetup.replayPlayed], then they come
     * after the new ones), shuffled, at most [GameSetup.rounds] of them. The 36 questions override it.
     */
    protected open fun pickCards(
        deck: List<C>,
        setup: GameSetup,
        played: Set<String>,
    ): List<C> = GameHistory.deal(eligible(deck, setup), played, setup.replayPlayed, setup.rounds, random, rules::itemId)

    /**
     * How many cards [pickCards] deals with [setup], without drawing them, [played] being the registered
     * item ids. The setup's counts come from it too: with `replayPlayed` off and no round limit it is the
     * number of new cards, with it on every card of the choice. The 36 questions override it with
     * [pickCards] itself, which does not shuffle.
     */
    protected open fun availableCount(
        deck: List<C>,
        setup: GameSetup,
        played: Set<String>,
    ): Int = GameHistory.pool(eligible(deck, setup), played, setup.replayPlayed, rules::itemId).size.coerceAtMost(setup.rounds)

    /**
     * The 36 questions' card id -> question number, which makes the save rebuild the game's section of
     * the person's notes; `null` (the other games) leaves the notes alone.
     */
    protected open fun notesQuestionNumbers(deck: List<C>): Map<String, Int>? = null

    /** The deck filtered by the spicy choice and the selected categories. */
    protected fun eligible(
        deck: List<C>,
        setup: GameSetup,
    ): List<C> =
        deck
            .filter { setup.spicyMode.admits(isSpicy(it)) }
            .filter { setup.selectedCategories.isEmpty() || categoryOf(it) in setup.selectedCategories }

    private data class Session<T>(
        val stage: GameStage = GameStage.SETUP,
        val setup: GameSetup = GameSetup(),
        val cards: List<T> = emptyList(),
        val ritual: RitualState? = null,
        val result: GameResult? = null,
        val sessionId: String = "",
        val startedAt: Long = 0L,
    )

    /** The person's game history as last read, or why the read failed. */
    private sealed interface HistoryRead {
        data class Loaded(
            val answers: List<GameAnswer>,
        ) : HistoryRead

        data class Failed(
            val message: String,
        ) : HistoryRead
    }

    /** The person as last read, or why the read failed. */
    private sealed interface PersonRead {
        data class Loaded(
            val person: Person?,
        ) : PersonRead

        data class Failed(
            val message: String,
        ) : PersonRead
    }

    private val deck = MutableStateFlow<Result<List<C>>?>(null)

    /** The Italian card of each item id: answers are saved from it, whatever the language of play. */
    private var canonical: Map<String, C> = emptyMap()

    private val session = MutableStateFlow(Session<C>())
    private val reloads = MutableStateFlow(0)
    private val exit = MutableStateFlow(ExitStatus.NONE)
    private val notices = MutableStateFlow<GameNotice?>(null)
    private val saves = SaveGate()
    private var latestPerson: Person? = null

    /** The person's game history as last read. */
    private var latestHistory: List<GameAnswer> = emptyList()

    /**
     * The answers this screen saved (or is saving): registered at once, before the history snapshot
     * shows them, so "play again" never deals the cards just played. One copy per answer id (a retry
     * replaces its match's answers); an answer leaves once the history holds its id, or when its save is
     * given up ([exitWithoutSaving]).
     */
    private var pendingAnswers: List<GameAnswer> = emptyList()

    /**
     * The spicy flag and gender this screen last wrote to the person: ahead of [latestPerson] until its
     * snapshot catches up, so a quick on-then-off still writes both and one write never undoes the other.
     */
    private var sentSpicy: Boolean? = null
    private var sentGender: Gender? = null
    private var setupInitialised = false
    private var deckRequested = false
    private var deckLoading = false

    private val _closed = MutableStateFlow(false)

    /** True once the screen should close (after "leave and save", or "leave without saving"). */
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    /** Where "leave and save" is; [ExitStatus.FAILED] asks to retry or to leave without saving. */
    val exitStatus: StateFlow<ExitStatus> = exit.asStateFlow()

    /** A message to show once, then cleared with [onNoticeShown]. */
    val notice: StateFlow<GameNotice?> = notices.asStateFlow()

    /**
     * What back and close do. Derived from the game alone, never from the loading flows, so a failed
     * read of the person or of the deck cannot switch off the "leave the game?" dialog.
     */
    val backAction: StateFlow<BackAction> =
        combine(session, exit) { s, e -> backActionOf(s, e) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, BackAction.EXIT)

    /**
     * The screen state: loading until both the person and the deck are there. A failed read of the
     * person during a game keeps the game on screen with the last person seen (the game itself lives
     * in [session], outside the reads); otherwise it is an error that [retry] starts again.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<UiState<GameScreenData<C>>> =
        reloads
            .flatMapLatest {
                combine(personReads(), historyReads(), deck, session) { read, history, loaded, s ->
                    uiStateOf(read, history, loaded, s)
                }.onStart { ensureDeck() }
                    .catch { emit(UiState.Error(it.message ?: LOAD_ERROR)) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    private fun personReads(): Flow<PersonRead> =
        observePerson(personId)
            .map<Person?, PersonRead> { PersonRead.Loaded(it) }
            .catch { emit(PersonRead.Failed(it.message ?: LOAD_ERROR)) }

    private fun historyReads(): Flow<HistoryRead> =
        observeGameAnswers(personId)
            .map<List<GameAnswer>, HistoryRead> { HistoryRead.Loaded(it) }
            .catch { emit(HistoryRead.Failed(it.message ?: HISTORY_ERROR)) }

    private fun uiStateOf(
        read: PersonRead,
        history: HistoryRead,
        loaded: Result<List<C>>?,
        s: Session<C>,
    ): UiState<GameScreenData<C>> {
        val person =
            when (read) {
                is PersonRead.Loaded -> read.person?.also { latestPerson = it }
                // Mid-game the game goes on with the last person seen; the save reads them again anyway.
                is PersonRead.Failed -> latestPerson.takeIf { s.stage != GameStage.SETUP } ?: return UiState.Error(read.message)
            }
        when (history) {
            is HistoryRead.Loaded -> {
                latestHistory = history.answers
                // Session changes also run this combine, even with no saves to reconcile.
                if (pendingAnswers.isNotEmpty()) {
                    val stored = history.answers.mapTo(HashSet()) { it.id }
                    pendingAnswers = pendingAnswers.filterNot { it.id in stored }
                }
            }
            // Only the setup needs the history (to leave out the cards already played); a game goes on.
            is HistoryRead.Failed -> if (s.stage == GameStage.SETUP) return UiState.Error(history.message)
        }
        val cards = loaded?.getOrNull().orEmpty()
        val failure = loaded?.exceptionOrNull()
        return when {
            person == null -> UiState.Error(MISSING_PERSON)
            loaded == null -> UiState.Loading
            failure != null -> UiState.Error(failure.message ?: DECK_ERROR)
            cards.isEmpty() -> UiState.Empty
            else -> {
                if (!setupInitialised) initSetup(person, cards)
                UiState.Success(
                    GameScreenData(
                        person = person,
                        stage = s.stage,
                        // The history may have changed since the last option: the counts follow it.
                        setup = if (s.stage == GameStage.SETUP) refreshed(s.setup, cards) else s.setup,
                        cards = s.cards,
                        ritual = s.ritual,
                        result = s.result,
                    ),
                )
            }
        }
    }

    /**
     * Loads the deck on the first subscription, not in `init`: the subclass's injected deck source
     * is not assigned yet while this base class is being constructed.
     *
     * Called again on every later subscription and on [playAgain]: while the screen is on the setup the
     * deck is loaded again, so a language changed in the meantime (with this ViewModel still alive) deals
     * the next game in the new language. Never during a game: the cards in play, their reveals and their
     * recap stay in the language they were dealt in. A reload that fails, finds the same cards, or ends
     * after a game started changes nothing.
     */
    private fun ensureDeck() {
        if (deckLoading) return
        val first = !deckRequested
        if (!first && (session.value.stage != GameStage.SETUP || deck.value?.isSuccess != true)) return
        deckRequested = true
        deckLoading = true
        viewModelScope.launch {
            val loaded = runCatching { loadCards().getOrThrow() }
            deckLoading = false
            if (first) {
                loaded.onSuccess { canonical = it.canonical.associateBy(rules::itemId) }
                deck.value = loaded.map { it.play }
            } else {
                loaded.onSuccess { cards ->
                    if (session.value.stage == GameStage.SETUP && cards.play != deck.value?.getOrNull()) {
                        canonical = cards.canonical.associateBy(rules::itemId)
                        deck.value = Result.success(cards.play)
                    }
                }
            }
        }
    }

    /** Starts the failed reads again: the person and, when it failed, the deck. */
    fun retry() {
        if (deck.value?.isFailure == true) {
            deck.value = null
            deckRequested = false
        }
        reloads.update { it + 1 }
    }

    private fun initSetup(
        person: Person,
        cards: List<C>,
    ) {
        setupInitialised = true
        val base = GameSetup(roundOptions = roundOptions, rounds = roundOptions.first(), spicy = person.spicyEnabled)
        session.update { it.copy(setup = refreshed(base, cards)) }
    }

    /** Recomputes the categories and the counts after an option (or the history) changed. */
    private fun refreshed(
        setup: GameSetup,
        cards: List<C>,
    ): GameSetup {
        val spicyTotal = cards.count(::isSpicy)
        // A deck without spicy cards cannot play "only spicy": it falls back to "spicy too".
        val spicyChoice = setup.copy(spicyOnly = setup.spicyOnly && setup.spicy && spicyTotal > 0, spicyTotal = spicyTotal)
        val categories = cards.filter { spicyChoice.spicyMode.admits(isSpicy(it)) }.map(::categoryOf).distinct()
        val selected = spicyChoice.selectedCategories.filterTo(mutableSetOf()) { it in categories }
        val next = spicyChoice.copy(categories = categories, selectedCategories = selected)
        val played = played(cards)
        val unlimited = next.copy(rounds = Int.MAX_VALUE)
        val newCount = availableCount(cards, unlimited.copy(replayPlayed = false), played)
        val choiceCount = availableCount(cards, unlimited.copy(replayPlayed = true), played)
        return next.copy(
            available = availableCount(cards, next, played),
            newCount = newCount,
            playedCount = choiceCount - newCount,
        )
    }

    /**
     * The item ids already registered for the person in this game, including the matches saved here: a
     * card guessed by Andrea counts only once it has a verdict ([GameHistory]), so a match left half
     * way does not use up its cards.
     */
    private fun played(cards: List<C>): Set<String> {
        val guessed = cards.associate { rules.itemId(it) to rules.needsGuess(it) }
        return GameHistory.playedItemIds(rules.type, latestHistory, pendingAnswers) { guessed[it] ?: true }
    }

    private fun updateSetup(transform: (GameSetup) -> GameSetup) {
        val cards = deck.value?.getOrNull() ?: return
        session.update { s -> if (s.stage != GameStage.SETUP) s else s.copy(setup = refreshed(transform(s.setup), cards)) }
    }

    /** Saves the person's gender (asked once, before the first game); a failure is reported. */
    fun setGender(gender: Gender) {
        val person = latestPerson ?: return
        sentGender = gender
        val update = withSent(person)
        viewModelScope.launch {
            upsertPerson(update).onFailure {
                if (sentGender == gender) sentGender = null
                notices.value = GameNotice.PERSON_NOT_SAVED
            }
        }
    }

    /**
     * Sets the spicy choice. Whether spicy cards are allowed at all is remembered on the person
     * (`spicyEnabled`); "only spicy" stays with this setup. If that write fails the choice goes back
     * to what the person has, and the failure is reported.
     */
    fun setSpicy(mode: SpicyMode) {
        updateSetup { it.copy(spicy = mode.spicy, spicyOnly = mode.only) }
        val enabled = mode.spicy
        val person = latestPerson ?: return
        if ((sentSpicy ?: person.spicyEnabled) == enabled) return
        sentSpicy = enabled
        val update = withSent(person)
        viewModelScope.launch {
            upsertPerson(update).onFailure { _ ->
                // Only the latest request moves the switch back: a newer one decides what is stored.
                if (sentSpicy == enabled) {
                    sentSpicy = null
                    updateSetup { it.copy(spicy = person.spicyEnabled, spicyOnly = false) }
                }
                notices.value = GameNotice.PERSON_NOT_SAVED
            }
        }
    }

    /** [person] with the values already written by this screen, which its snapshot may not show yet. */
    private fun withSent(person: Person): Person =
        person.copy(spicyEnabled = sentSpicy ?: person.spicyEnabled, gender = sentGender ?: person.gender)

    /** The [notice] was shown. */
    fun onNoticeShown() {
        notices.value = null
    }

    /** Adds or removes a category from the selection (an empty selection means all). */
    fun toggleCategory(category: String) =
        updateSetup { s ->
            val selected = if (category in s.selectedCategories) s.selectedCategories - category else s.selectedCategories + category
            s.copy(selectedCategories = selected)
        }

    /** Clears the category selection (all categories). */
    fun selectAllCategories() = updateSetup { it.copy(selectedCategories = emptySet()) }

    /** Sets how many cards the game deals. */
    fun setRounds(rounds: Int) = updateSetup { it.copy(rounds = rounds) }

    /** The 36 questions: the set to start (or resume) from. */
    fun setStartSet(set: Int) = updateSetup { it.copy(startSet = set) }

    /** Puts the cards already played with this person back in the game (to change an answer), or not. */
    fun setReplayPlayed(enabled: Boolean) = updateSetup { it.copy(replayPlayed = enabled) }

    /** Deals the cards and starts the rite with the shuffle, as a new match (a new `sessionId`). */
    fun start() {
        val all = deck.value?.getOrNull() ?: return
        val s = session.value
        if (s.stage != GameStage.SETUP) return
        // Recomputed with the latest history, which may have arrived after the last option changed.
        val setup = refreshed(s.setup, all)
        if (!setup.canStart) return
        val cards = pickCards(all, setup, played(all))
        if (cards.isEmpty()) return
        session.value =
            s.copy(
                stage = GameStage.PLAYING,
                setup = setup,
                cards = cards,
                ritual = Ritual.start(rules.order, cards.map(rules::needsGuess)),
                result = null,
                sessionId = UUID.randomUUID().toString(),
                startedAt = clock.millis(),
            )
    }

    /** The shuffle animation is over. */
    fun onShuffleDone() = move(Ritual::shuffleDone)

    /** The covered phone was unlocked. */
    fun onUnlock() = move(Ritual::unlock)

    /** The current player answered the current card. */
    fun onAnswer(value: String) = onAnswerTurn(expected = null, value = value)

    /** Ignores taps on a card that is already transitioning out. Null skips the visible card. */
    internal fun onAnswerTurn(
        expected: RitualPhase.Answer?,
        value: String?,
    ) = move { state ->
        when {
            expected != null && state.phase != expected -> state
            value == null -> Ritual.skip(state)
            else ->
                Ritual.answer(state, value) { i, real, guess ->
                    val cards = session.value.cards
                    cards.getOrNull(i)?.let { rules.score(it, real, guess) }
                }
        }
    }

    /** The current player skipped the card (or ran out of time). */
    fun onSkip() = move(Ritual::skip)

    /** The person judged the revealed free-text answer. */
    fun onJudge(outcome: GameOutcome) = move { Ritual.judge(it, outcome) }

    /** Leaves the current reveal. */
    fun onNext() = move(Ritual::next)

    /**
     * Ends the game now, keeping (and saving) what was already played, then closes the screen; it
     * closes only once the save succeeded or there was nothing to save. A failed save sets
     * [exitStatus] to [ExitStatus.FAILED]: call this again to retry, or [exitWithoutSaving].
     */
    fun exitAndSave() {
        val s = session.value
        val ritual = s.ritual
        if (s.stage == GameStage.SETUP || ritual == null) {
            _closed.value = true
            return
        }
        exit.value = ExitStatus.LEAVING
        when {
            s.stage == GameStage.PLAYING -> finishGame(Ritual.finish(ritual))
            s.result?.save == SaveStatus.FAILED -> save()
            s.result?.save == SaveStatus.SAVING -> Unit // closes when that save ends
            else -> _closed.value = true
        }
    }

    /**
     * Closes the screen after a failed save, giving up on it: its answers no longer count as registered,
     * since they were never written.
     */
    fun exitWithoutSaving() {
        val s = session.value
        if (s.result?.save == SaveStatus.FAILED) pendingAnswers = pendingAnswers.filterNot { it.sessionId == s.sessionId }
        _closed.value = true
    }

    /** Back to the end screen from the failed-save dialog (its "try again" stays there). */
    fun dismissExitError() {
        exit.value = ExitStatus.NONE
    }

    /**
     * Back to the setup for another game with the same person; not while this one is being saved, nor
     * after its save failed (only "try again" or leaving is offered then, so a result is never dropped
     * without a choice and its answers never decide the next deal without being written).
     */
    fun playAgain() {
        val s = session.value
        val save = s.result?.save
        if (s.stage != GameStage.FINISHED || save == SaveStatus.SAVING || save == SaveStatus.FAILED) return
        exit.value = ExitStatus.NONE
        // A new match starts again from the new cards only: replaying is asked for each time.
        val setup = s.setup.copy(replayPlayed = false)
        session.value = s.copy(stage = GameStage.SETUP, setup = setup, cards = emptyList(), ritual = null, result = null)
        // The language may have changed since this game was dealt.
        ensureDeck()
    }

    /** Retries a failed save from the end screen. */
    fun retrySave() {
        if (session.value.result?.save == SaveStatus.FAILED) save()
    }

    private fun move(transform: (RitualState) -> RitualState) {
        val s = session.value
        val ritual = s.ritual ?: return
        if (s.stage != GameStage.PLAYING) return
        val next = transform(ritual)
        if (next === ritual) return
        session.value = s.copy(ritual = next)
        if (next.phase == RitualPhase.Finished) finishGame(next)
    }

    private fun finishGame(ritual: RitualState) {
        session.update { it.copy(stage = GameStage.FINISHED, ritual = ritual, result = resultOf(it, ritual)) }
        save()
    }

    private fun resultOf(
        s: Session<C>,
        ritual: RitualState,
    ): GameResult {
        val answers = buildAnswers(s, ritual)
        // The recap shows the cards as they were played, in the app's language.
        val shown = buildAnswers(s, ritual, inPlayLanguage = true)
        return GameResult(
            percent = SessionAnswers.percentOf(ritual),
            score = ritual.score,
            scoredCount = ritual.scoredCount,
            answered = answers.size,
            // In the language of play, one for each fact saved.
            facts = SessionAnswers.facts(rules, s.cards, ritual),
            save = SaveStatus.IDLE,
            recap = Recap.build(rules, s.cards, shown, skipped = ritual.items.count { it.skipped }),
        )
    }

    /**
     * The answers of the game, with category, prompt and fact from the Italian cards (what is saved), or
     * from the cards as played when [inPlayLanguage].
     */
    private fun buildAnswers(
        s: Session<C>,
        ritual: RitualState,
        inPlayLanguage: Boolean = false,
    ) = SessionAnswers.build(
        rules = rules,
        cards = s.cards,
        state = ritual,
        personId = personId,
        sessionId = s.sessionId,
        gender = latestPerson?.gender,
        startedAt = s.startedAt,
        canonical = { card -> if (inPlayLanguage) card else canonical[rules.itemId(card)] ?: card },
    )

    /**
     * Saves the finished game, at most once at a time and never again once it succeeded ([SaveGate]):
     * the status turns [SaveStatus.SAVING] before anything runs, so a second tap is a no-op. The save
     * itself is [NonCancellable] (closing the screen does not abort it) and bounded in time. A game
     * with nothing answered saves nothing.
     */
    private fun save() {
        val s = session.value
        val ritual = s.ritual
        if (s.stage != GameStage.FINISHED || ritual == null) return
        val sessionId = s.sessionId
        if (!saves.tryBegin(sessionId)) return
        val answers = buildAnswers(s, ritual)
        if (answers.isEmpty()) {
            saveEnded(sessionId, SaveStatus.IDLE)
            return
        }
        // Registered at once: "play again" must not deal them before the history snapshot shows them. A
        // retry replaces the copies of its first attempt instead of adding new ones.
        pendingAnswers = pendingAnswers.filterNot { it.sessionId == sessionId } + answers
        val questionNumbers = deck.value?.getOrNull()?.let(::notesQuestionNumbers)
        setSaveStatus(sessionId, SaveStatus.SAVING)
        viewModelScope.launch {
            val ok =
                withContext(NonCancellable) {
                    runCatching {
                        withTimeout(SAVE_TIMEOUT_MILLIS) { saveGameSession(personId, answers, questionNumbers) }
                    }.isSuccess
                }
            saveEnded(sessionId, if (ok) SaveStatus.SAVED else SaveStatus.FAILED)
        }
    }

    private fun saveEnded(
        sessionId: String,
        status: SaveStatus,
    ) {
        saves.end(sessionId, status)
        setSaveStatus(sessionId, status)
        if (exit.value == ExitStatus.LEAVING && session.value.sessionId == sessionId) {
            if (status == SaveStatus.FAILED) exit.value = ExitStatus.FAILED else _closed.value = true
        }
    }

    /** Sets the save status of the end screen, only if it still shows match [sessionId]. */
    private fun setSaveStatus(
        sessionId: String,
        status: SaveStatus,
    ) = session.update { if (it.sessionId != sessionId) it else it.copy(result = it.result?.copy(save = status)) }

    private fun backActionOf(
        s: Session<C>,
        e: ExitStatus,
    ): BackAction =
        when {
            e == ExitStatus.LEAVING -> BackAction.WAIT
            s.stage == GameStage.PLAYING -> BackAction.CONFIRM
            s.stage == GameStage.FINISHED && s.result?.save == SaveStatus.SAVING -> BackAction.WAIT
            s.stage == GameStage.FINISHED && s.result?.save == SaveStatus.FAILED -> BackAction.CONFIRM
            else -> BackAction.EXIT
        }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L

        /** Upper bound of a whole save, so a read that never answers cannot leave "Saving…" forever. */
        const val SAVE_TIMEOUT_MILLIS = 60_000L
        const val MISSING_PERSON = "Person not found"
        const val DECK_ERROR = "Deck not available"
        const val LOAD_ERROR = "Person not available"
        const val HISTORY_ERROR = "Game history not available"
    }
}
