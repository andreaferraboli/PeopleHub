package com.peoplehub.feature.games.group

import com.peoplehub.core.domain.group.GroupAnswer
import com.peoplehub.core.domain.group.GroupFinal
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupPlayer
import com.peoplehub.core.domain.group.GroupRecovery
import com.peoplehub.core.domain.group.GroupResult
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.group.GroupStage
import com.peoplehub.core.domain.group.LobbyGuest
import com.peoplehub.core.domain.model.Account
import com.peoplehub.core.domain.model.CheckInThreshold
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.PeopleFilter
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.AuthRepository
import com.peoplehub.core.domain.repository.GroupGameRepository
import com.peoplehub.core.domain.repository.PeopleRepository
import com.peoplehub.core.domain.usecase.CreateGroupGameUseCase
import com.peoplehub.core.domain.usecase.GetPeopleUseCase
import com.peoplehub.core.domain.usecase.GroupDecision
import com.peoplehub.core.domain.usecase.ImportGroupGameUseCase
import com.peoplehub.core.domain.usecase.ReadGroupResultUseCase
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.deck.PiuMenoDeck
import com.peoplehub.feature.games.deck.PortraitDeck
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloDeck
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.deck.RegaliDeck
import com.peoplehub.feature.games.deck.TrentaseiDeck
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

private class FakeAuthRepository(
    private val signedIn: Account? = Account("owner", "andrea@example.com", "Andrea"),
) : AuthRepository {
    override val account: Flow<Account?> = flowOf(signedIn)

    override fun currentAccount(): Account? = signedIn

    override suspend fun signInWithGoogle(idToken: String): Result<Unit> = Result.success(Unit)

    override suspend fun signOut() = Unit
}

private class FakePeopleRepository(initial: List<Person> = emptyList()) : PeopleRepository {
    val people = MutableStateFlow(initial)

    override fun observePeople(filter: PeopleFilter): Flow<List<Person>> = people

    override fun observePerson(id: String): Flow<Person?> = flowOf(people.value.firstOrNull { it.id == id })

    override fun observeAllTags(): Flow<List<String>> = flowOf(emptyList())

    override suspend fun getPerson(id: String): Person? = people.value.firstOrNull { it.id == id }

    override suspend fun getAllPeople(): List<Person> = people.value

    override suspend fun upsertPerson(person: Person): String = person.id

    override suspend fun updateLastCheckIn(personId: String, lastCheckInEpochMillis: Long?) = Unit

    override suspend fun bulkSetNotificationsEnabled(personIds: List<String>, enabled: Boolean) = Unit

    override suspend fun bulkSetBirthdayOnly(personIds: List<String>, birthdayOnly: Boolean) = Unit

    override suspend fun bulkSetCheckInThreshold(personIds: List<String>, threshold: CheckInThreshold?) = Unit

    override suspend fun bulkSetCheckInDisabled(personIds: List<String>, disabled: Boolean) = Unit

    override suspend fun deletePerson(id: String) = Unit

    override suspend fun deleteAll() = Unit
}

private class FakeDeckSource : DeckSource {
    private val pairs =
        QuestoQuelloDeck(
            pairs = listOf(QuestoQuelloPair("qq-001", "Cibo", QuestoQuelloChoice("Pizza"), QuestoQuelloChoice("Sushi"))),
        )

    override suspend fun piuMeno(): Result<LocalizedDeck<PiuMenoDeck>> = Result.success(LocalizedDeck(PiuMenoDeck(), PiuMenoDeck()))

    override suspend fun questoQuello(): Result<LocalizedDeck<QuestoQuelloDeck>> = Result.success(LocalizedDeck(pairs, pairs))

    override suspend fun trentasei(): Result<LocalizedDeck<TrentaseiDeck>> =
        Result.success(LocalizedDeck(TrentaseiDeck(), TrentaseiDeck()))

    override suspend fun regali(): Result<LocalizedDeck<RegaliDeck>> = Result.success(LocalizedDeck(RegaliDeck(), RegaliDeck()))

    override suspend fun portrait(game: GameType): Result<LocalizedDeck<PortraitDeck>> =
        Result.success(LocalizedDeck(PortraitDeck(emptyList()), PortraitDeck(emptyList())))
}

private class FakeGroupGameRepository(
    var recovery: GroupRecovery,
    var final: GroupFinal,
    initialStage: GroupStage = GroupStage.PLAYING,
) : GroupGameRepository {
    val stageFlow = MutableStateFlow(initialStage)
    val guestsFlow = MutableStateFlow<List<LobbyGuest>>(emptyList())
    var stageOverride: ((Int) -> Flow<GroupStage>)? = null
    var bindHandler: suspend (GroupSession, String) -> Boolean = { _, _ -> true }
    var stageCalls = 0
    var recoverCalls = 0
    var readFinalCalls = 0
    var beginImportCalls = 0
    var finishCalls = 0
    val boundUids = mutableListOf<String>()
    val savedSeats = mutableListOf<Triple<String, String, List<GameAnswer>>>()

    override suspend fun recover(): GroupRecovery {
        recoverCalls += 1
        return recovery
    }

    override suspend fun create(setup: GroupSetup): GroupSession = requireNotNull(recovery.session)

    override fun stage(session: GroupSession): Flow<GroupStage> {
        stageCalls += 1
        return stageOverride?.invoke(stageCalls) ?: stageFlow
    }

    override fun guests(session: GroupSession): Flow<List<LobbyGuest>> = guestsFlow

    override suspend fun bind(session: GroupSession, uid: String): Boolean {
        boundUids += uid
        return bindHandler(session, uid)
    }

    override suspend fun cancelLobby(session: GroupSession) = Unit

    override suspend fun readFinal(session: GroupSession): GroupFinal {
        readFinalCalls += 1
        return final
    }

    override suspend fun beginImport(session: GroupSession) {
        beginImportCalls += 1
    }

    override suspend fun decide(session: GroupSession, before: GroupLinks, after: GroupLinks, newPerson: Person?) {
        final = final.copy(links = after)
    }

    override suspend fun save(session: GroupSession, pid: String, personId: String, answers: List<GameAnswer>) {
        savedSeats += Triple(pid, personId, answers)
        final = final.copy(links = final.links.copy(saved = final.links.saved + pid))
    }

    override suspend fun finish(session: GroupSession) {
        finishCalls += 1
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class GroupViewModelTest {
    private val now = Instant.parse("2026-12-13T10:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val session = GroupSession("owner", "game-1", "AB23XY", now.toEpochMilli() + 60_000L)
    private val lorenzo = Person(id = "lorenzo", firstName = "Lorenzo", lastName = "Rossi")
    private val answer = GroupAnswer(1, "qq-001", "a", 123L, null, null)
    private val host = GroupPlayer("host", "Andrea", 0, 1, listOf(answer))
    private val linkedGuest = GroupPlayer("p01", "Lollo", 0, 2, listOf(answer))
    private val unlinkedGuest = GroupPlayer("p02", "Sara", 0, 3, listOf(answer))
    private val defaultFinal =
        GroupFinal(
            game = GameType.QUESTO_QUELLO,
            spicy = false,
            itemIds = listOf("qq-001"),
            round = 1,
            result = GroupResult(GameType.QUESTO_QUELLO, 500L, listOf(host, linkedGuest, unlinkedGuest)),
            links = GroupLinks(personIds = mapOf(linkedGuest.pid to lorenzo.id)),
        )

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.createViewModel(
        games: FakeGroupGameRepository,
        people: FakePeopleRepository = FakePeopleRepository(listOf(lorenzo)),
    ): GroupViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return GroupViewModel(
            games = games,
            auth = FakeAuthRepository(),
            createGame = CreateGroupGameUseCase(games),
            readResult = ReadGroupResultUseCase(games),
            importGame = ImportGroupGameUseCase(games, clock),
            getPeople = GetPeopleUseCase(people),
            decks = FakeDeckSource(),
            clock = clock,
        )
    }

    @Test
    fun `bind timeout keeps Host mounted with error banner and retryHost recovers`() =
        runTest {
            val games = FakeGroupGameRepository(GroupRecovery(session, expired = false), defaultFinal)
            val stall = CompletableDeferred<Boolean>()
            games.bindHandler = { _, _ -> stall.await() }
            val vm = createViewModel(games)
            runCurrent()

            assertEquals(UiState.Success(GroupStep.Host(session)), vm.state.value)

            vm.ready(session, "anon-1")
            advanceTimeBy(30_000L)
            runCurrent()

            assertEquals(UiState.Success(GroupStep.Host(session, error = GroupViewModel.HOST_SYNC)), vm.state.value)

            games.bindHandler = { _, _ -> true }
            vm.retryHost()
            runCurrent()

            assertEquals(listOf("anon-1", "anon-1"), games.boundUids)
            assertEquals(UiState.Success(GroupStep.Host(session, ended = false, error = null)), vm.state.value)
        }

    @Test
    fun `native listener and bind errors in Host do not unmount WebView and retryHost recovers`() =
        runTest {
            val games = FakeGroupGameRepository(GroupRecovery(session, expired = false), defaultFinal)
            var failListener = true
            games.stageOverride = { call ->
                if (call == 1) {
                    flowOf(GroupStage.PLAYING)
                } else if (failListener) {
                    flow { throw IllegalStateException("listener failed") }
                } else {
                    games.stageFlow
                }
            }
            games.bindHandler = { _, _ -> throw IllegalStateException("offline") }
            val vm = createViewModel(games)
            runCurrent()

            assertEquals(UiState.Success(GroupStep.Host(session, error = GroupViewModel.HOST_SYNC)), vm.state.value)

            vm.ready(session, "anon-1")
            runCurrent()
            assertEquals(UiState.Success(GroupStep.Host(session, error = GroupViewModel.HOST_SYNC)), vm.state.value)

            failListener = false
            games.bindHandler = { _, _ -> true }
            vm.retryHost()
            runCurrent()

            assertEquals(UiState.Success(GroupStep.Host(session, ended = false, error = null)), vm.state.value)

            games.stageFlow.value = GroupStage.ENDED
            runCurrent()
            assertEquals(UiState.Success(GroupStep.Host(session, ended = true, error = null)), vm.state.value)
        }

    @Test
    fun `ended prefetches result while keeping Host open and close moves to Recap`() =
        runTest {
            val games = FakeGroupGameRepository(GroupRecovery(session, expired = false), defaultFinal)
            val vm = createViewModel(games)
            runCurrent()

            assertEquals(UiState.Success(GroupStep.Host(session)), vm.state.value)

            games.stageFlow.value = GroupStage.ENDED
            runCurrent()

            assertEquals(UiState.Success(GroupStep.Host(session, ended = true, error = null)), vm.state.value)
            assertEquals(1, games.readFinalCalls)
            assertEquals(0, games.beginImportCalls)

            vm.close(session)
            runCurrent()

            val success = vm.state.value as UiState.Success
            val recap = success.data as GroupStep.Recap
            assertEquals(1, games.readFinalCalls)
            assertEquals(1, games.beginImportCalls)
            assertEquals(setOf(linkedGuest.pid), recap.review.links.saved)
            assertEquals(listOf(unlinkedGuest), recap.review.remaining)
            assertEquals(1, games.savedSeats.size)
            assertEquals(lorenzo.id, games.savedSeats.single().second)
        }

    @Test
    fun `close before ended exits to Empty without starting import`() =
        runTest {
            val games = FakeGroupGameRepository(GroupRecovery(session, expired = false), defaultFinal)
            val vm = createViewModel(games)
            runCurrent()

            vm.close(session)
            runCurrent()

            assertEquals(UiState.Empty, vm.state.value)
            assertEquals(0, games.beginImportCalls)
        }

    @Test
    fun `expiry transitions to EXPIRED error and triggers cleanup recovery`() =
        runTest {
            val games = FakeGroupGameRepository(GroupRecovery(session, expired = false), defaultFinal)
            val vm = createViewModel(games)
            runCurrent()

            assertEquals(1, games.recoverCalls)
            assertEquals(UiState.Success(GroupStep.Host(session)), vm.state.value)

            advanceTimeBy(60_000L)
            runCurrent()

            assertEquals(UiState.Error(GroupViewModel.EXPIRED), vm.state.value)
            assertEquals(2, games.recoverCalls)
        }

    @Test
    fun `bind returning false transitions to HOST_LOST error`() =
        runTest {
            val games = FakeGroupGameRepository(GroupRecovery(session, expired = false), defaultFinal)
            games.bindHandler = { _, _ -> false }
            val vm = createViewModel(games)
            runCurrent()

            vm.ready(session, "other-anon")
            runCurrent()

            assertEquals(UiState.Error(GroupViewModel.HOST_LOST), vm.state.value)
        }

    @Test
    fun `decide retries saving when a seat is already linked to a live person instead of failing`() =
        runTest {
            val singleLinked =
                defaultFinal.copy(
                    result = GroupResult(GameType.QUESTO_QUELLO, 500L, listOf(host, linkedGuest)),
                    links = GroupLinks(personIds = mapOf(linkedGuest.pid to lorenzo.id)),
                )
            val games = FakeGroupGameRepository(GroupRecovery(session, expired = false), singleLinked, GroupStage.ENDED)
            val people = FakePeopleRepository(emptyList())
            val vm = createViewModel(games, people)
            runCurrent()

            val initial = (vm.state.value as UiState.Success).data as GroupStep.Recap
            assertEquals(listOf(linkedGuest), initial.review.remaining)

            vm.continueImport(importing = true)
            people.people.value = listOf(lorenzo)
            vm.decide(GroupDecision.Skip)
            runCurrent()

            val after = (vm.state.value as UiState.Success).data as GroupStep.Recap
            assertTrue(after.review.remaining.isEmpty())
            assertEquals(setOf(linkedGuest.pid), after.review.links.saved)
            assertEquals(1, games.savedSeats.size)
            assertEquals(1, games.finishCalls)
            assertNull((vm.state.value as? UiState.Error)?.message)
        }
}
