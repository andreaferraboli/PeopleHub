package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Interest
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.GameAnswerRepository
import com.peoplehub.core.domain.repository.PeopleRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * In-memory [GameAnswerRepository]. [observeForPerson] never emits, like a listener that is off while
 * the phone is offline: the use case must read the history with [getForPerson] instead.
 */
private class FakeGameAnswerRepository : GameAnswerRepository {
    val stored = linkedMapOf<String, GameAnswer>()
    val saveCalls = mutableListOf<List<GameAnswer>>()
    var reads = 0
    var failReads = false

    override fun observeForPerson(personId: String): Flow<List<GameAnswer>> = flow { awaitCancellation() }

    override suspend fun getForPerson(personId: String): List<GameAnswer> {
        reads++
        check(!failReads) { "offline" }
        return stored.values.filter { it.personId == personId }.sortedByDescending { it.at }
    }

    override suspend fun saveAll(answers: List<GameAnswer>) {
        saveCalls += answers
        answers.forEach { stored[it.id] = it }
    }
}

class GameUseCasesTest {
    private val gameAnswers = FakeGameAnswerRepository()
    private val people = mockk<PeopleRepository>(relaxed = true)
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC)
    private val useCase = SaveGameSessionUseCase(gameAnswers, people, clock)

    /** 2026-12-03 and 2026-12-10 at noon UTC, as epoch millis. */
    private val dec3 = Instant.parse("2026-12-03T12:00:00Z").toEpochMilli()
    private val dec10 = Instant.parse("2026-12-10T12:00:00Z").toEpochMilli()
    private val numbers = mapOf("q36-01" to 1, "q36-02" to 2)

    private fun answer(
        id: String,
        itemId: String,
        fact: String?,
        at: Long,
    ) = GameAnswer(
        id = id,
        personId = "p",
        sessionId = "s",
        game = GameType.QUESTO_QUELLO,
        itemId = itemId,
        category = "Cibo",
        prompt = "Pizza o Sushi?",
        real = "a",
        guess = "b",
        outcome = GameOutcome.MISS,
        fact = fact,
        at = at,
    )

    private fun question(
        id: String,
        itemId: String,
        real: String,
        at: Long,
    ) = GameAnswer(
        id = id,
        personId = "p",
        sessionId = "s-$at",
        game = GameType.TRENTASEI,
        itemId = itemId,
        category = "36 domande · Set I",
        prompt = if (itemId == "q36-01") "Chi vorresti a cena?" else "Vorresti essere famosa?",
        real = real,
        guess = "boh",
        outcome = GameOutcome.CLOSE,
        fact = null,
        at = at,
    )

    /** A person stored in a variable, so a second save sees what the first one wrote. */
    private fun storedPerson(notes: String): () -> Person {
        var person = Person(id = "p", firstName = "Ada", lastName = "", notes = notes)
        coEvery { people.getPerson("p") } answers { person }
        coEvery { people.upsertPerson(any()) } answers {
            person = firstArg()
            person.id
        }
        return { person }
    }

    @Test
    fun `saves the answers with ids and projects the whole history into interests`() =
        runTest {
            gameAnswers.stored["old"] = answer("old", "qq-1", "Mare più di Montagna", at = 1)
            coEvery { people.getPerson("p") } returns
                Person(id = "p", firstName = "Ada", lastName = "", interests = listOf(Interest("A", "1")))

            useCase("p", listOf(answer("", "qq-2", "Pizza più di Sushi", at = 2)))

            val stored = gameAnswers.saveCalls.single().single()
            assertTrue(stored.id.isNotEmpty())
            coVerify {
                people.upsertPerson(
                    match {
                        it.interests == listOf(Interest("A", "1"), Interest("🎲 Cibo", "Pizza più di Sushi · Mare più di Montagna")) &&
                            it.notes.isEmpty()
                    },
                )
            }
        }

    @Test
    fun `the history is read once with the one-shot read, never by waiting on the listener`() =
        runTest {
            gameAnswers.stored["old"] = answer("old", "qq-1", "Mare più di Montagna", at = 1)
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            // observeForPerson never emits: if the use case waited on it, this test would hang.
            useCase("p", listOf(answer("new", "qq-2", "Pizza più di Sushi", at = 2)))

            assertEquals(1, gameAnswers.reads)
            val expected = listOf(Interest("🎲 Cibo", "Pizza più di Sushi · Mare più di Montagna"))
            coVerify { people.upsertPerson(match { it.interests == expected }) }
        }

    @Test
    fun `a rematch with a changed answer replaces the old fact in the interests`() =
        runTest {
            gameAnswers.stored["old"] = answer("old", "qq-1", "Pizza più di Sushi", at = 1)
            coEvery { people.getPerson("p") } returns
                Person(id = "p", firstName = "Ada", lastName = "", interests = listOf(Interest("🎲 Cibo", "Pizza più di Sushi")))

            useCase("p", listOf(answer("new", "qq-1", "Sushi più di Pizza", at = 2)))

            coVerify { people.upsertPerson(match { it.interests == listOf(Interest("🎲 Cibo", "Sushi più di Pizza")) }) }
        }

    @Test
    fun `a failed history read fails the save after queueing the answers, and leaves the person alone`() =
        runTest {
            gameAnswers.failReads = true
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            val result = runCatching { useCase("p", listOf(question("x", "q36-01", "Mia nonna", at = dec3)), numbers) }

            assertTrue(result.isFailure)
            assertEquals(setOf("x"), gameAnswers.stored.keys)
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }

    @Test
    fun `the 36 questions section is appended after the existing notes`() =
        runTest {
            val person = storedPerson("Ama il jazz.\n")

            useCase("p", listOf(question("x", "q36-01", "Mia nonna", at = dec3)), numbers)

            assertEquals("Ama il jazz.\n\n🎲 36 domande\n1. Chi vorresti a cena? (3 dicembre 2026): Mia nonna", person().notes)
        }

    @Test
    fun `a retried save rewrites the same answers and keeps one section`() =
        runTest {
            val person = storedPerson("Ama il jazz.")
            val answers = listOf(question("stable", "q36-01", "Mia nonna", at = dec3))

            useCase("p", answers, numbers)
            useCase("p", answers, numbers)

            assertEquals(setOf("stable"), gameAnswers.stored.keys)
            assertEquals("Ama il jazz.\n\n🎲 36 domande\n1. Chi vorresti a cena? (3 dicembre 2026): Mia nonna", person().notes)
            coVerify(exactly = 1) { people.upsertPerson(any()) }
        }

    @Test
    fun `a question played again replaces its line, with the new date, and keeps the other answers`() =
        runTest {
            val person = storedPerson("Ama il jazz.")
            useCase("p", listOf(question("a1", "q36-01", "Mia nonna", at = dec3), question("a2", "q36-02", "No", at = dec3 + 1)), numbers)

            useCase("p", listOf(question("b1", "q36-01", "Mio nonno", at = dec10)), numbers)

            assertEquals(
                "Ama il jazz.\n\n🎲 36 domande\n" +
                    "1. Chi vorresti a cena? (10 dicembre 2026): Mio nonno\n" +
                    "2. Vorresti essere famosa? (3 dicembre 2026): No",
                person().notes,
            )
        }

    @Test
    fun `the dated blocks of the previous version are absorbed into the section`() =
        runTest {
            gameAnswers.stored["a1"] = question("a1", "q36-01", "Mia nonna", at = dec3)
            val person =
                storedPerson(
                    "Ama il jazz.\n\n36 domande, 3 dicembre 2026:\n1. Chi vorresti a cena?: Mia nonna\n\nRegalo: un libro.",
                )

            useCase("p", listOf(question("b1", "q36-01", "Mio nonno", at = dec10)), numbers)

            assertEquals(
                "Ama il jazz.\n\n🎲 36 domande\n1. Chi vorresti a cena? (10 dicembre 2026): Mio nonno\n\nRegalo: un libro.",
                person().notes,
            )
        }

    @Test
    fun `other games leave the notes alone`() =
        runTest {
            coEvery { people.getPerson("p") } returns
                Person(id = "p", firstName = "Ada", lastName = "", notes = "36 domande, 3 dicembre 2026:\n1. Domanda: Sì")

            useCase("p", listOf(answer("x", "qq-1", null, at = 1)))

            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }

    @Test
    fun `the person is not rewritten when nothing changes`() =
        runTest {
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            useCase("p", listOf(answer("x", "qq-1", null, at = 1)))

            assertEquals(1, gameAnswers.saveCalls.size)
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }

    @Test
    fun `an answer of another person is refused before anything is written`() =
        runTest {
            val result = runCatching { useCase("q", listOf(answer("x", "qq-1", "f", at = 1))) }

            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            assertTrue(gameAnswers.saveCalls.isEmpty())
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }
}
