package com.peoplehub.feature.games.play

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.engine.GameRules
import com.peoplehub.feature.games.engine.Ritual
import com.peoplehub.feature.games.engine.RitualPhase
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.engine.SessionAnswers
import com.peoplehub.feature.games.navigation.GamePlayRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlin.random.Random

/** Where a game screen is: choosing the options, playing, or on the final score. */
enum class GameStage { SETUP, PLAYING, FINISHED }

/**
 * The options of a game before it starts.
 *
 * @property categories every category of the deck (after the spicy filter), in deck order.
 * @property selectedCategories the chosen ones; empty means all.
 * @property available how many cards the current choice allows.
 * @property startSet the 36 questions' starting set (1..3); unused by the other games.
 */
data class GameSetup(
    val categories: List<String> = emptyList(),
    val selectedCategories: Set<String> = emptySet(),
    val rounds: Int = 10,
    val roundOptions: List<Int> = listOf(10, 15, 20),
    val spicy: Boolean = false,
    val available: Int = 0,
    val startSet: Int = 1,
) {
    /** Whether a game can start with these options. */
    val canStart: Boolean get() = available > 0
}

/** Save state of the finished game. */
enum class SaveStatus { IDLE, SAVING, SAVED, FAILED }

/**
 * The outcome of a finished game, for the end screen.
 *
 * @property percent the share of points over the judged cards (0..100).
 * @property facts the new facts about the person, as they go into the interests.
 * @property answered how many cards have a saved result.
 */
data class GameResult(
    val percent: Int,
    val score: Double,
    val scoredCount: Int,
    val answered: Int,
    val facts: List<String>,
    val save: SaveStatus,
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
 * The shared ViewModel of the four games: it loads the person and the deck, owns the [Ritual] state
 * machine and saves the session at the end (or when leaving mid-game) with [SaveGameSessionUseCase].
 * Each game subclasses it with its [GameRules] and its deck.
 *
 * The person id comes from [GamePlayRoute].
 */
abstract class RitualViewModel<C>(
    savedStateHandle: SavedStateHandle,
    protected val rules: GameRules<C>,
    observePerson: ObservePersonUseCase,
    private val upsertPerson: UpsertPersonUseCase,
    private val saveGameSession: SaveGameSessionUseCase,
    private val clock: Clock,
) : ViewModel() {
    /** The person playing with Andrea. */
    val personId: String = savedStateHandle.toRoute<GamePlayRoute>().personId

    /** Random source of the shuffles (overridable in tests). */
    protected open val random: Random = Random.Default

    /** Round counts offered in the setup. */
    protected open val roundOptions: List<Int> = listOf(10, 15, 20)

    /** Loads the whole deck of the game. */
    protected abstract suspend fun loadCards(): Result<List<C>>

    /** The category used for the setup filter. */
    protected abstract fun categoryOf(card: C): String

    /** Whether the card is shown only to people with `spicyEnabled`. */
    protected abstract fun isSpicy(card: C): Boolean

    /**
     * The cards of a new game: the deck without spicy cards (unless enabled), restricted to the
     * selected categories, shuffled, [GameSetup.rounds] of them. The 36 questions override it.
     */
    protected open fun pickCards(
        deck: List<C>,
        setup: GameSetup,
    ): List<C> = eligible(deck, setup).shuffled(random).take(setup.rounds)

    /** How many cards [setup] allows (the setup's "available"). */
    protected open fun availableCount(
        deck: List<C>,
        setup: GameSetup,
    ): Int = eligible(deck, setup).size.coerceAtMost(setup.rounds)

    /** The block appended to the person's notes when the game is saved, or `null`. */
    protected open fun notesBlock(
        cards: List<C>,
        state: RitualState,
        gender: Gender?,
        today: LocalDate,
    ): String? = null

    /** The deck filtered by the spicy switch and the selected categories. */
    protected fun eligible(
        deck: List<C>,
        setup: GameSetup,
    ): List<C> =
        deck
            .filter { setup.spicy || !isSpicy(it) }
            .filter { setup.selectedCategories.isEmpty() || categoryOf(it) in setup.selectedCategories }

    private data class Session<T>(
        val stage: GameStage = GameStage.SETUP,
        val setup: GameSetup = GameSetup(),
        val cards: List<T> = emptyList(),
        val ritual: RitualState? = null,
        val result: GameResult? = null,
        val sessionId: String = "",
        val startedAt: Long = 0L,
        val saved: Boolean = false,
    )

    private val deck = MutableStateFlow<Result<List<C>>?>(null)
    private val session = MutableStateFlow(Session<C>())
    private var latestPerson: Person? = null
    private var setupInitialised = false

    private val _closed = MutableStateFlow(false)

    /** True once the screen should close (after "exit and save"). */
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    /** The screen state: loading until both the person and the deck are there. */
    val state: StateFlow<UiState<GameScreenData<C>>> =
        combine(observePerson(personId), deck, session) { person, loaded, s ->
            latestPerson = person
            val ui: UiState<GameScreenData<C>> =
                when {
                    person == null -> UiState.Error(MISSING_PERSON)
                    loaded == null -> UiState.Loading
                    loaded.isFailure -> UiState.Error(loaded.exceptionOrNull()?.message ?: DECK_ERROR)
                    else -> {
                        val cards = loaded.getOrDefault(emptyList())
                        if (cards.isEmpty()) {
                            UiState.Empty
                        } else {
                            if (!setupInitialised) initSetup(person, cards)
                            UiState.Success(
                                GameScreenData(
                                    person = person,
                                    stage = s.stage,
                                    setup = s.setup,
                                    cards = s.cards,
                                    ritual = s.ritual,
                                    result = s.result,
                                ),
                            )
                        }
                    }
                }
            ui
        }.onStart { ensureDeck() }
            .catch { emit(UiState.Error(it.message ?: DECK_ERROR)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    private var deckRequested = false

    /**
     * Loads the deck on the first subscription, not in `init`: the subclass's injected deck source
     * is not assigned yet while this base class is being constructed.
     */
    private fun ensureDeck() {
        if (deckRequested) return
        deckRequested = true
        viewModelScope.launch { deck.value = runCatching { loadCards().getOrThrow() } }
    }

    private fun initSetup(
        person: Person,
        cards: List<C>,
    ) {
        setupInitialised = true
        val base = GameSetup(roundOptions = roundOptions, rounds = roundOptions.first(), spicy = person.spicyEnabled)
        session.update { it.copy(setup = refreshed(base, cards)) }
    }

    /** Recomputes the categories and the available count after an option changed. */
    private fun refreshed(
        setup: GameSetup,
        cards: List<C>,
    ): GameSetup {
        val categories = cards.filter { setup.spicy || !isSpicy(it) }.map(::categoryOf).distinct()
        val selected = setup.selectedCategories.filterTo(mutableSetOf()) { it in categories }
        val next = setup.copy(categories = categories, selectedCategories = selected)
        return next.copy(available = availableCount(cards, next))
    }

    private fun updateSetup(transform: (GameSetup) -> GameSetup) {
        val cards = deck.value?.getOrNull() ?: return
        session.update { s -> if (s.stage != GameStage.SETUP) s else s.copy(setup = refreshed(transform(s.setup), cards)) }
    }

    /** Saves the person's gender (asked once, before the first game). */
    fun setGender(gender: Gender) {
        val person = latestPerson ?: return
        viewModelScope.launch { upsertPerson(person.copy(gender = gender)) }
    }

    /** Toggles the spicy cards for this person and remembers it on the person. */
    fun setSpicy(enabled: Boolean) {
        updateSetup { it.copy(spicy = enabled) }
        val person = latestPerson ?: return
        if (person.spicyEnabled != enabled) {
            viewModelScope.launch { upsertPerson(person.copy(spicyEnabled = enabled)) }
        }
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

    /** Deals the cards and starts the rite with the shuffle. */
    fun start() {
        val all = deck.value?.getOrNull() ?: return
        val s = session.value
        if (s.stage != GameStage.SETUP || !s.setup.canStart) return
        val cards = pickCards(all, s.setup)
        if (cards.isEmpty()) return
        session.value =
            s.copy(
                stage = GameStage.PLAYING,
                cards = cards,
                ritual = Ritual.start(rules.order, cards.map(rules::needsGuess)),
                result = null,
                sessionId = UUID.randomUUID().toString(),
                startedAt = clock.millis(),
                saved = false,
            )
    }

    /** The shuffle animation is over. */
    fun onShuffleDone() = move(Ritual::shuffleDone)

    /** The covered phone was unlocked. */
    fun onUnlock() = move(Ritual::unlock)

    /** The current player answered the current card. */
    fun onAnswer(value: String) =
        move { state ->
            Ritual.answer(state, value) { i, real, guess ->
                session.value.cards.getOrNull(i)?.let { rules.score(it, real, guess) }
            }
        }

    /** The current player skipped the card (or ran out of time). */
    fun onSkip() = move(Ritual::skip)

    /** The person judged the revealed free-text answer. */
    fun onJudge(outcome: GameOutcome) = move { Ritual.judge(it, outcome) }

    /** Leaves the current reveal. */
    fun onNext() = move(Ritual::next)

    /** Ends the game now, keeping (and saving) what was already played; the screen then closes. */
    fun exitAndSave() {
        val s = session.value
        if (s.stage == GameStage.PLAYING && s.ritual != null) {
            val ended = Ritual.finish(s.ritual)
            session.value = s.copy(ritual = ended)
            viewModelScope.launch {
                persist(ended)
                _closed.value = true
            }
        } else {
            _closed.value = true
        }
    }

    /** Back to the setup for another game with the same person. */
    fun playAgain() {
        session.update { s ->
            s.copy(stage = GameStage.SETUP, cards = emptyList(), ritual = null, result = null, saved = false)
        }
    }

    /** Retries a failed save from the end screen. */
    fun retrySave() {
        val ritual = session.value.ritual ?: return
        session.update { it.copy(saved = false) }
        viewModelScope.launch { persist(ritual) }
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
        session.update { it.copy(stage = GameStage.FINISHED, result = resultOf(ritual, SaveStatus.SAVING)) }
        viewModelScope.launch { persist(ritual) }
    }

    private fun resultOf(
        ritual: RitualState,
        save: SaveStatus,
    ): GameResult {
        val answers = buildAnswers(ritual)
        return GameResult(
            percent = SessionAnswers.percentOf(ritual),
            score = ritual.score,
            scoredCount = ritual.scoredCount,
            answered = answers.size,
            facts = answers.mapNotNull { it.fact },
            save = save,
        )
    }

    private fun buildAnswers(ritual: RitualState) =
        session.value.let { s ->
            SessionAnswers.build(
                rules = rules,
                cards = s.cards,
                state = ritual,
                personId = personId,
                sessionId = s.sessionId,
                gender = latestPerson?.gender,
                startedAt = s.startedAt,
            )
        }

    /** Saves once per game; a game with nothing completed saves nothing. */
    private suspend fun persist(ritual: RitualState) {
        val s = session.value
        if (s.saved) return
        val answers = buildAnswers(ritual)
        val notes = notesBlock(s.cards, ritual, latestPerson?.gender, LocalDate.now(clock))
        val status =
            if (answers.isEmpty() && notes == null) {
                SaveStatus.IDLE
            } else {
                val ok = runCatching { saveGameSession(personId, answers, notes) }.isSuccess
                if (ok) SaveStatus.SAVED else SaveStatus.FAILED
            }
        session.update { it.copy(saved = status == SaveStatus.SAVED, result = it.result?.copy(save = status)) }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val MISSING_PERSON = "Person not found"
        const val DECK_ERROR = "Deck not available"
    }
}
