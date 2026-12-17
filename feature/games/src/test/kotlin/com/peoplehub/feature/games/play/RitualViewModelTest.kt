package com.peoplehub.feature.games.play

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.internalToRoute
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameFact
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.GameAnswerRepository
import com.peoplehub.core.domain.repository.PeopleRepository
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloDeck
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.engine.QuestoQuelloRules
import com.peoplehub.feature.games.engine.RecapAnswer
import com.peoplehub.feature.games.engine.RecapPrompt
import com.peoplehub.feature.games.navigation.GamePlayRoute
import com.peoplehub.feature.games.questoquello.QuestoQuelloViewModel
import com.peoplehub.feature.games.ui.SpicyMode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * In-memory game history. [snapshot] is what the listener shows: the saves reach it only when
 * [publishSaves] is on, so a test can hold the snapshot back as Firestore does until it catches up.
 */
private class FakeGameAnswerRepository : GameAnswerRepository {
    val stored = linkedMapOf<String, GameAnswer>()
    val snapshot = MutableStateFlow<List<GameAnswer>>(emptyList())
    var publishSaves = true
    var failSaves = false

    override fun observeForPerson(personId: String): Flow<List<GameAnswer>> = snapshot

    override suspend fun getForPerson(personId: String): List<GameAnswer> = stored.values.toList()

    override suspend fun saveAll(answers: List<GameAnswer>) {
        check(!failSaves) { "offline" }
        answers.forEach { stored[it.id] = it }
        if (publishSaves) publish()
    }

    /** The listener catches up with everything stored. */
    fun publish() {
        snapshot.value = stored.values.toList()
    }
}

/**
 * The shared game ViewModel driven through Questo o quello (turns by block, every card guessed), with a
 * fake history: what a new match deals, and what the end screen allows after a save.
 * `SavedStateHandle.toRoute` decodes the route through a `Bundle`, which needs Android: its
 * implementation is stubbed with the route instead.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RitualViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC)
    private val person = Person(id = "p", firstName = "Ada", lastName = "")
    private val history = FakeGameAnswerRepository()
    private val people =
        mockk<PeopleRepository>(relaxed = true) {
            every { observePerson("p") } returns flowOf(person)
            coEvery { getPerson("p") } returns person
            coEvery { upsertPerson(any()) } returns "p"
        }

    private fun pair(n: Int) =
        QuestoQuelloPair(id = "qq-$n", category = "Cibo", a = QuestoQuelloChoice("A$n"), b = QuestoQuelloChoice("B$n"))

    private fun inEnglish(choice: QuestoQuelloChoice) = choice.copy(label = "En${choice.label}")

    private fun answer(
        itemId: String,
        outcome: GameOutcome?,
    ) = GameAnswer(
        id = "old-$itemId",
        personId = "p",
        sessionId = "old",
        game = GameType.QUESTO_QUELLO,
        itemId = itemId,
        category = "Cibo",
        prompt = "A o B?",
        real = QuestoQuelloRules.A,
        guess = outcome?.let { QuestoQuelloRules.A },
        outcome = outcome,
        fact = null,
        at = 1,
    )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(SAVED_STATE_HANDLE_KT)
        every { any<SavedStateHandle>().internalToRoute(GamePlayRoute::class, any()) } returns GamePlayRoute("p", "questo_quello")
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(SAVED_STATE_HANDLE_KT)
        Dispatchers.resetMain()
    }

    /**
     * @param english plays a translation of the deck ("En" before every label), the app being in English.
     * @param spicyCount how many of the deck's last cards are spicy.
     */
    private fun TestScope.viewModel(
        deckSize: Int,
        english: Boolean = false,
        spicyCount: Int = 0,
    ): QuestoQuelloViewModel {
        val deck = QuestoQuelloDeck(pairs = (1..deckSize).map { pair(it).copy(spicy = it > deckSize - spicyCount) })
        val played =
            if (!english) {
                deck
            } else {
                deck.copy(pairs = deck.pairs.map { it.copy(a = inEnglish(it.a), b = inEnglish(it.b)) })
            }
        val decks = mockk<DeckSource> { coEvery { questoQuello() } returns Result.success(LocalizedDeck(played, deck)) }
        val vm =
            QuestoQuelloViewModel(
                mockk<SavedStateHandle>(relaxed = true),
                decks,
                ObservePersonUseCase(people),
                UpsertPersonUseCase(people),
                SaveGameSessionUseCase(history, people, clock),
                ObserveGameAnswersUseCase(history),
                clock,
            )
        backgroundScope.launch { vm.state.collect {} }
        testScheduler.advanceUntilIdle()
        return vm
    }

    private fun QuestoQuelloViewModel.data(): GameScreenData<QuestoQuelloPair> {
        dispatcher.scheduler.advanceUntilIdle()
        val current = state.value
        check(current is UiState.Success) { "state is $current" }
        return current.data
    }

    private fun QuestoQuelloViewModel.setup(): GameSetup = data().setup

    /** The person answers every card, then Andrea guesses them all, then every reveal is seen. */
    private fun QuestoQuelloViewModel.playMatch() {
        onShuffleDone()
        onUnlock()
        val count = data().cards.size
        repeat(count) { onAnswer(QuestoQuelloRules.A) }
        onUnlock()
        repeat(count) { onAnswer(QuestoQuelloRules.B) }
        repeat(count) { onNext() }
    }

    @Test
    fun `the setup counts as played only the cards answered to the end`() =
        runTest(dispatcher) {
            history.snapshot.value =
                listOf(
                    answer("qq-1", GameOutcome.MATCH),
                    answer("qq-2", GameOutcome.MISS),
                    // Left before Andrea's guess: not played.
                    answer("qq-3", outcome = null),
                )
            val vm = viewModel(deckSize = 5)

            val setup = vm.setup()
            assertEquals(3, setup.newCount)
            assertEquals(2, setup.playedCount)
            assertEquals(3, setup.available)

            vm.setReplayPlayed(true)
            assertEquals(5, vm.setup().available)
        }

    @Test
    fun `only spicy deals the spicy cards alone, as many as there are`() =
        runTest(dispatcher) {
            val vm = viewModel(deckSize = 20, spicyCount = 4)
            assertEquals(SpicyMode.OFF, vm.setup().spicyMode)
            assertEquals(4, vm.setup().spicyTotal)
            assertEquals(10, vm.setup().available)

            vm.setSpicy(SpicyMode.ONLY)
            assertEquals(SpicyMode.ONLY, vm.setup().spicyMode)
            assertEquals(4, vm.setup().available)
            vm.start()
            assertEquals(4, vm.data().cards.size)
            assertTrue(vm.data().cards.all { it.spicy })
        }

    @Test
    fun `a deck without spicy cards cannot play only spicy`() =
        runTest(dispatcher) {
            val vm = viewModel(deckSize = 12)
            assertEquals(0, vm.setup().spicyTotal)

            vm.setSpicy(SpicyMode.ONLY)
            assertEquals(SpicyMode.INCLUDED, vm.setup().spicyMode)
            assertEquals(10, vm.setup().available)
        }

    @Test
    fun `a match left half way saves the answers without using up the cards`() =
        runTest(dispatcher) {
            val vm = viewModel(deckSize = 4)
            vm.start()
            vm.onShuffleDone()
            vm.onUnlock()
            vm.onAnswer(QuestoQuelloRules.A)
            vm.onAnswer(QuestoQuelloRules.B)

            vm.exitAndSave()
            advanceUntilIdle()

            assertTrue(vm.closed.value)
            assertEquals(2, history.stored.size)
            assertTrue(history.stored.values.all { it.real != null && it.outcome == null })
            vm.playAgain()
            assertEquals(GameStage.SETUP, vm.data().stage)
            assertEquals(4, vm.setup().newCount)
            assertEquals(0, vm.setup().playedCount)
        }

    @Test
    fun `play again waits for a failed save, which can be retried`() =
        runTest(dispatcher) {
            history.failSaves = true
            val vm = viewModel(deckSize = 3)
            vm.start()
            vm.playMatch()
            assertEquals(SaveStatus.FAILED, vm.data().result?.save)

            vm.playAgain()
            assertEquals(GameStage.FINISHED, vm.data().stage)

            vm.retrySave()
            assertEquals(SaveStatus.FAILED, vm.data().result?.save)
            history.failSaves = false
            vm.retrySave()
            assertEquals(SaveStatus.SAVED, vm.data().result?.save)
            assertEquals(3, history.stored.size)

            vm.playAgain()
            assertEquals(GameStage.SETUP, vm.data().stage)
            assertEquals(0, vm.setup().newCount)
            assertEquals(3, vm.setup().playedCount)
        }

    @Test
    fun `the answers just saved count before their snapshot and leave once it shows them`() =
        runTest(dispatcher) {
            history.publishSaves = false
            val vm = viewModel(deckSize = 3)
            vm.start()
            vm.playMatch()
            assertEquals(SaveStatus.SAVED, vm.data().result?.save)

            // The snapshot has not caught up: the cards just played are registered anyway.
            vm.playAgain()
            assertEquals(0, vm.setup().newCount)
            assertEquals(3, vm.setup().playedCount)

            history.publish()
            assertEquals(3, vm.setup().playedCount)

            // Deleted elsewhere afterwards: only the history decided, so the cards are new again.
            history.snapshot.value = emptyList()
            assertEquals(3, vm.setup().newCount)
            assertEquals(0, vm.setup().playedCount)
        }

    @Test
    fun `a match played in English saves the Italian cards and shows the English ones in the recap`() =
        runTest(dispatcher) {
            val vm = viewModel(deckSize = 3, english = true)
            vm.start()
            assertTrue(vm.data().cards.all { it.a.label.startsWith("En") })
            vm.playMatch()
            assertEquals(SaveStatus.SAVED, vm.data().result?.save)

            val saved = history.stored.values.sortedBy { it.itemId }
            assertEquals(listOf("A1 o B1?", "A2 o B2?", "A3 o B3?"), saved.map { it.prompt })
            assertEquals(listOf("A1 più di B1", "A2 più di B2", "A3 più di B3"), saved.map { it.fact })
            assertTrue(saved.all { it.category == "Cibo" })
            val result = vm.data().result
            val recap = result?.recap?.missed.orEmpty()
            assertEquals(
                setOf(RecapPrompt.Choice("EnA1", "EnB1"), RecapPrompt.Choice("EnA2", "EnB2"), RecapPrompt.Choice("EnA3", "EnB3")),
                recap.map { it.prompt }.toSet(),
            )
            // The facts of the end screen are in the language of play; the saved ones stay Italian (above).
            assertEquals(
                setOf(GameFact.Prefers("EnA1", "EnB1"), GameFact.Prefers("EnA2", "EnB2"), GameFact.Prefers("EnA3", "EnB3")),
                result?.facts.orEmpty().toSet(),
            )
            val reals = recap.map { it.real }
            assertEquals(setOf(RecapAnswer.Text("EnA1"), RecapAnswer.Text("EnA2"), RecapAnswer.Text("EnA3")), reals.toSet())
        }

    private companion object {
        /** The JVM class of navigation's `SavedStateHandle.kt`, home of `toRoute`'s implementation. */
        const val SAVED_STATE_HANDLE_KT = "androidx.navigation.SavedStateHandleKt"
    }
}
