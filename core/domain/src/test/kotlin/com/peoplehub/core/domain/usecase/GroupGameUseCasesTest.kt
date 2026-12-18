package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.group.GroupAnswer
import com.peoplehub.core.domain.group.GroupCard
import com.peoplehub.core.domain.group.GroupFinal
import com.peoplehub.core.domain.group.GroupGuest
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupPlayer
import com.peoplehub.core.domain.group.GroupResult
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.GroupGameRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.coVerifySequence
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class GroupGameUseCasesTest {
    private val games = mockk<GroupGameRepository>(relaxUnitFun = true)
    private val clock = Clock.fixed(Instant.ofEpochMilli(1000L), ZoneOffset.UTC)
    private val read = ReadGroupResultUseCase(games)
    private val importGame = ImportGroupGameUseCase(games, clock)
    private val session = GroupSession("owner", "session", "AB23XY", 86_400_000L)
    private val card = GroupCard.Pair("qq-001", "Cibo", "Pizza", "Sushi")
    private val answer = GroupAnswer(1, card.id, "a", 123L, null, null)
    private val host = GroupPlayer("host", "Andrea", 0, 1, listOf(answer))
    private val guest = GroupPlayer("p01", "Lollo", 0, 2, listOf(answer))
    private val silent = GroupPlayer("p02", "Lollo", 0, 3, emptyList())
    private val result = GroupResult(card.game, 500L, listOf(host, guest, silent))
    private val links = GroupLinks(personIds = mapOf(silent.pid to "lorenzo"))
    private val final = GroupFinal(card.game, false, listOf(card.id), 1, result, links)
    private val review = GroupReview(session, final, listOf(card))

    @Test
    fun `setup trims aliases and counts distinct eligible cards for the chosen game`() =
        runTest {
            val create = CreateGroupGameUseCase(games)
            val reserved = GroupGuest("  Ada  ", "ada", Gender.FEMALE)
            val setup = GroupSetup(roundCount = 1, guests = listOf(reserved))
            val cards = listOf(card, card, card.copy(id = "qq-098", spicy = true))
            coEvery { games.create(any()) } returns session

            val invalid =
                listOf(
                    setup.copy(game = GameType.ALBUM),
                    setup.copy(game = GameType.REGALI),
                    setup.copy(roundCount = 2),
                    setup.copy(openJoin = false, guests = emptyList()),
                    setup.copy(guests = listOf(reserved, reserved.copy(name = "A"))),
                    setup.copy(guests = listOf(GroupGuest("A\nB"))),
                    setup.copy(guests = listOf(GroupGuest("a".repeat(33)))),
                    setup.copy(guests = List(20) { GroupGuest("A") }),
                )
            invalid.forEach { options ->
                assertTrue(runCatching { create(options, cards) }.exceptionOrNull() is IllegalArgumentException)
            }
            coVerify(exactly = 0) { games.create(any()) }
            assertEquals("https://peoplehub-af26.web.app/g/AB23XY", create(setup, cards).url)
            coVerify { games.create(setup.copy(guests = listOf(reserved.copy(name = "Ada")))) }
            assertEquals(session, create(setup.copy(roundCount = 2, spicy = true, guests = emptyList()), cards))
        }

    @Test
    fun `without host consent a spicy card invalidates the entire result before any writes`() =
        runTest {
            coEvery { games.readFinal(session) } returns final
            val failed = runCatching { read(session) { listOf(card.copy(spicy = true)) } }
            assertTrue(failed.exceptionOrNull() is IllegalArgumentException)
            coVerifySequence { games.readFinal(session) }
        }

    @Test
    fun `linked seats without answers are acknowledged first then the owner can skip the namesake`() =
        runTest {
            val afterSave = importGame(review, setOf("lorenzo"))
            assertEquals(setOf("p02"), afterSave.links.saved)
            assertEquals(listOf(guest), afterSave.remaining)

            val done = importGame(afterSave, setOf("lorenzo"), GroupDecision.Skip)
            assertTrue(done.remaining.isEmpty())
            assertEquals(setOf("p01"), done.links.skipped)
            coVerifySequence {
                games.beginImport(session)
                games.save(session, "p02", "lorenzo", emptyList())
                games.decide(session, afterSave.links, done.links, null)
                games.finish(session)
            }
        }

    @Test
    fun `a failed save after creating a person resumes from the link without creating the person again`() =
        runTest {
            val before = links.copy(saved = setOf("p02"))
            val checkpoint = slot<GroupLinks>()
            val person = slot<Person>()
            coEvery { games.decide(session, before, capture(checkpoint), capture(person)) } returns Unit
            coEvery { games.save(session, "p01", any(), any()) } throws IllegalStateException("offline")

            val create = GroupDecision.Create("  Lorenzo  ", Gender.MALE)
            val failed = runCatching { importGame(review.copy(links = before), emptySet(), create) }
            assertTrue(failed.isFailure)
            val id = person.captured.id
            assertEquals(4, UUID.fromString(id).version())
            assertEquals(Person(id, "Lorenzo", "", gender = Gender.MALE, createdAt = clock.instant()), person.captured)
            assertEquals(id, checkpoint.captured.personIds["p01"])
            assertEquals(Gender.MALE, checkpoint.captured.genders["p01"])
            assertEquals(before.saved, checkpoint.captured.saved)
            coVerify(exactly = 0) { games.finish(any()) }

            coEvery { games.readFinal(session) } returns final.copy(links = checkpoint.captured)
            coEvery { games.save(session, "p01", id, any()) } returns Unit
            val retry = read(session) { listOf(card) }
            val done = importGame(retry, setOf(id))
            assertTrue(done.remaining.isEmpty())
            coVerifySequence {
                games.decide(session, before, checkpoint.captured, person.captured)
                games.save(session, "p01", id, any())
                games.readFinal(session)
                games.beginImport(session)
                games.save(session, "p01", id, match { it.single().fact == "Pizza più di Sushi" })
                games.finish(session)
            }
        }

    @Test
    fun `an existing person is bound before saving and a stale choice cannot replace a live person`() =
        runTest {
            val before = links.copy(saved = setOf("p02"), personIds = links.personIds + ("p01" to "removed"))
            val pending = review.copy(links = before)
            val existing = Person("new", "Lorenzo", "Rossi")
            val decision = GroupDecision.Link(existing)

            val changed = runCatching { importGame(pending, setOf("removed", "new"), decision) }
            assertTrue(changed.exceptionOrNull() is IllegalArgumentException)
            val done = importGame(pending, setOf("new"), decision)
            val after = before.copy(personIds = before.personIds + ("p01" to "new"))
            assertEquals(setOf("p01", "p02"), done.links.saved)
            coVerifySequence {
                games.decide(session, before, after, null)
                games.save(session, "p01", "new", match { it.single().personId == "new" })
                games.finish(session)
            }
        }

    @Test
    fun `an open-join guest can be linked to a person whose reserved slot never joined`() =
        runTest {
            val before =
                GroupLinks(
                    personIds = mapOf(silent.pid to "lorenzo", "p04" to "marco"),
                    genders = mapOf("p04" to Gender.MALE),
                    saved = setOf(silent.pid),
                )
            val marco = Person("marco", "Marco", "Verdi", gender = Gender.MALE)
            val done = importGame(review.copy(links = before), setOf("lorenzo", "marco"), GroupDecision.Link(marco))
            val expectedAfter =
                GroupLinks(
                    personIds = mapOf(silent.pid to "lorenzo", guest.pid to "marco"),
                    genders = mapOf(guest.pid to Gender.MALE),
                    saved = setOf(silent.pid),
                )
            assertEquals(setOf(silent.pid, guest.pid), done.links.saved)
            assertTrue("p04" !in done.links.personIds)
            coVerifySequence {
                games.decide(session, before, expectedAfter, null)
                games.save(session, guest.pid, "marco", match { it.single().personId == "marco" })
                games.finish(session)
            }
        }

    @Test
    fun `skips unrecognized cards in the review and saves all recognized answers`() =
        runTest {
            val missing = GroupAnswer(2, "qq-999", "b", 200L, null, null)
            val playerWithExtra = silent.copy(rank = 2, answers = listOf(answer, missing))
            val driftedResult = GroupResult(card.game, 500L, listOf(host, playerWithExtra))
            val driftedFinal =
                GroupFinal(
                    game = card.game,
                    spicy = false,
                    itemIds = listOf(card.id, "qq-999"),
                    round = 2,
                    result = driftedResult,
                    links = links,
                )
            coEvery { games.readFinal(session) } returns driftedFinal

            val loaded = read(session) { listOf(card) }
            assertEquals(setOf("qq-999"), loaded.skippedCards)

            val done = importGame(loaded, setOf("lorenzo"))
            assertEquals(setOf("qq-999"), done.skippedCards)
            assertTrue(done.remaining.isEmpty())
            coVerifySequence {
                games.readFinal(session)
                games.beginImport(session)
                games.save(session, silent.pid, "lorenzo", match { it.map { a -> a.itemId } == listOf(card.id) })
                games.finish(session)
            }
        }

    @Test
    fun `a decision while a live-linked guest still needs saving raises a specific error and retrying saves it`() =
        runTest {
            val failed = runCatching { importGame(review, setOf("lorenzo"), GroupDecision.Skip) }
            val error = failed.exceptionOrNull()
            assertTrue(error is PendingLinkedGuestException)
            assertEquals(silent.pid, (error as PendingLinkedGuestException).pid)

            val retried = importGame(review, setOf("lorenzo"), decision = null)
            assertEquals(setOf(silent.pid), retried.links.saved)
            assertEquals(listOf(guest), retried.remaining)
            assertEquals(setOf("lorenzo"), retried.liveIds)
        }

    @Test
    fun `spicy only counts and accepts spicy cards only`() =
        runTest {
            val create = CreateGroupGameUseCase(games)
            val spicy = card.copy(id = "qq-098", spicy = true)
            val cards = listOf(card, spicy)
            coEvery { games.create(any()) } returns session

            val only = GroupSetup(roundCount = 1, spicy = true, spicyOnly = true)
            assertEquals(session, create(only, cards))
            assertTrue(runCatching { create(only.copy(roundCount = 2), cards) }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching { create(only, listOf(card)) }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching { create(only.copy(spicy = false), cards) }.exceptionOrNull() is IllegalArgumentException)

            val spicyFinal = final.copy(spicy = true, spicyOnly = true, itemIds = listOf(spicy.id))
            val answer = GroupAnswer(1, spicy.id, "a", 123L, null, null)
            val players = result.players.map { it.copy(answers = if (it.answers.isEmpty()) emptyList() else listOf(answer)) }
            coEvery { games.readFinal(session) } returns spicyFinal.copy(result = result.copy(players = players))
            assertEquals(listOf(spicy), read(session) { cards }.cards)

            coEvery { games.readFinal(session) } returns final.copy(spicy = true, spicyOnly = true)
            assertTrue(runCatching { read(session) { cards } }.exceptionOrNull() is IllegalArgumentException)
        }

    @Test
    fun `pinned rematch seats must be distinct guest seats and free guests fill the gaps`() =
        runTest {
            val create = CreateGroupGameUseCase(games)
            coEvery { games.create(any()) } returns session
            val setup =
                GroupSetup(
                    roundCount = 1,
                    guests = listOf(GroupGuest("Ada", pid = "p03"), GroupGuest("Bea"), GroupGuest("Cleo", pid = "p01")),
                )
            assertEquals(session, create(setup, listOf(card)))
            assertEquals(listOf("p03", "p02", "p01"), setup.seatIds())
            val invalid =
                listOf(
                    setup.copy(guests = listOf(GroupGuest("Ada", pid = "p01"), GroupGuest("Bea", pid = "p01"))),
                    setup.copy(guests = listOf(GroupGuest("Ada", pid = "host"))),
                    setup.copy(guests = listOf(GroupGuest("Ada", pid = "p20"))),
                )
            invalid.forEach { options ->
                assertTrue(runCatching { create(options, listOf(card)) }.exceptionOrNull() is IllegalArgumentException)
            }
        }

    @Test
    fun `a rematch keeps the final roster on the same seats with live links and drops the host`() {
        val links = GroupLinks(personIds = mapOf("p01" to "lollo", "p04" to "gone"), genders = mapOf("p01" to Gender.MALE))
        // p02 and p03 never joined the old game: the roster has a gap the rematch must keep.
        val roster = result.copy(players = listOf(host, guest, silent.copy(pid = "p04")))
        val review = GroupReview(session, final.copy(spicy = true, spicyOnly = true, result = roster), listOf(card), links = links)

        val setup = PrepareGroupRematchUseCase()(review, setOf("lollo"))

        assertEquals(
            listOf(GroupGuest("Lollo", "lollo", Gender.MALE, "p01"), GroupGuest("Lollo", null, null, "p04")),
            setup.guests,
        )
        assertEquals(listOf("p01", "p04"), setup.seatIds())
        assertEquals(card.game, setup.game)
        assertEquals(1, setup.roundCount)
        assertTrue(setup.spicy && setup.spicyOnly)
    }

    @Test
    fun `a rematch is announced on the old game and released after the outcome`() =
        runTest {
            val next = GroupSession("owner", "next", "CD45ZW", 86_400_000L)
            val rematch = CreateGroupRematchUseCase(CreateGroupGameUseCase(games), games)
            val setup = GroupSetup(roundCount = 1, guests = listOf(GroupGuest("Ada", pid = "p01")))
            coEvery { games.create(any()) } returns next
            every { games.releaseCleanup(any()) } returns Unit

            assertEquals(GroupRematch(next, announced = true), rematch(session, setup, listOf(card)))
            coVerify(exactly = 1) { games.linkNext(session, next) }
            verify(exactly = 1) { games.releaseCleanup(session) }
        }

    @Test
    fun `a failing announcement is retried and then left to the host with the new game kept`() =
        runTest {
            val next = GroupSession("owner", "next", "CD45ZW", 86_400_000L)
            val rematch = CreateGroupRematchUseCase(CreateGroupGameUseCase(games), games)
            val setup = GroupSetup(roundCount = 1)
            coEvery { games.create(any()) } returns next
            every { games.releaseCleanup(any()) } returns Unit

            // A transient failure: the second attempt goes through.
            coEvery { games.linkNext(session, next) } throws IllegalStateException("offline") andThen Unit
            assertTrue(rematch(session, setup, listOf(card)).announced)
            coVerify(exactly = 2) { games.linkNext(session, next) }

            // A lasting failure: three attempts, then the host reads the code out.
            coEvery { games.linkNext(session, next) } throws IllegalStateException("expired")
            val failed = rematch(session, setup, listOf(card))
            assertFalse(failed.announced)
            assertEquals(next, failed.session)
            coVerify(exactly = 5) { games.linkNext(session, next) }
            // The old game's cleanup waits for each outcome, never for a single attempt.
            verify(exactly = 2) { games.releaseCleanup(session) }
            coVerifyOrder {
                games.linkNext(session, next)
                games.linkNext(session, next)
                games.linkNext(session, next)
                games.releaseCleanup(session)
            }
        }

    @Test
    fun `a test game is created with bots on the first seats and never with a real person`() =
        runTest {
            val create = CreateGroupGameUseCase(games)
            coEvery { games.create(any()) } returns session
            val test = GroupSetup(roundCount = 1, guests = GroupSetup.bots(3), testBots = 3)
            assertEquals(listOf("Bot Ada", "Bot Bruno", "Bot Carla"), test.guests.map { it.name })
            assertEquals(session, create(test, listOf(card)))

            val invalid =
                listOf(
                    test.copy(guests = GroupSetup.bots(2) + GroupGuest("Lollo", "lollo", pid = "p03")),
                    test.copy(guests = GroupSetup.bots(2)),
                    test.copy(openJoin = false),
                    test.copy(guests = GroupSetup.bots(8) + GroupGuest("Bot Zeta"), testBots = 9),
                    test.copy(testBots = -1),
                )
            invalid.forEach { options ->
                assertTrue(runCatching { create(options, listOf(card)) }.exceptionOrNull() is IllegalArgumentException)
            }
            coVerify(exactly = 1) { games.create(any()) }
            assertEquals(8, GroupSetup.BOT_LIMIT)
        }

    @Test
    fun `a test game skips the import entirely and only schedules the cleanup`() =
        runTest {
            val bot = guest.copy(pid = "p01", name = "Bot Ada")
            val tester = guest.copy(pid = "p02", name = "Andrea 2")
            val test = final.copy(result = result.copy(players = listOf(host, bot, tester)), links = GroupLinks(), testBots = 1)
            val review = GroupReview(session, test, listOf(card))
            assertTrue(review.remaining.isEmpty())

            val done = importGame(review, setOf("lorenzo"))

            assertTrue(done.remaining.isEmpty())
            assertTrue(runCatching { importGame(review, emptySet(), GroupDecision.Skip) }.isFailure)
            coVerifySequence {
                games.beginImport(session)
                games.finish(session)
            }
            coVerify(exactly = 0) { games.save(any(), any(), any(), any()) }
            coVerify(exactly = 0) { games.decide(any(), any(), any(), any()) }
        }

    @Test
    fun `a test rematch keeps the bots on their seats and the testers on theirs`() {
        val bot = guest.copy(pid = "p01", name = "Bot Ada")
        val tester = guest.copy(pid = "p03", name = "Tester")
        val test = final.copy(result = result.copy(players = listOf(host, bot, tester)), links = GroupLinks(), testBots = 2)

        val setup = PrepareGroupRematchUseCase()(GroupReview(session, test, listOf(card)), setOf("lorenzo"))

        assertEquals(2, setup.testBots)
        assertTrue(setup.openJoin)
        assertEquals(
            listOf(GroupGuest("Bot Ada", pid = "p01"), GroupGuest("Bot Bruno", pid = "p02"), GroupGuest("Tester", pid = "p03")),
            setup.guests,
        )
        assertTrue(setup.guests.all { it.personId == null })
    }
}
