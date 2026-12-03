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
    private val useCase = SaveGameSessionUseCase(gameAnswers, people)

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

    @Test
    fun `saves the answers with ids and projects the whole history into interests`() =
        runTest {
            gameAnswers.stored["old"] = answer("old", "qq-1", "Mare più di Montagna", at = 1)
            coEvery { people.getPerson("p") } returns
                Person(id = "p", firstName = "Ada", lastName = "", interests = listOf(Interest("A", "1")))

            useCase("p", listOf(answer("", "qq-2", "Pizza più di Sushi", at = 2)), notesBlock = null)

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
            useCase("p", listOf(answer("new", "qq-2", "Pizza più di Sushi", at = 2)), notesBlock = null)

            assertEquals(1, gameAnswers.reads)
            val expected = listOf(Interest("🎲 Cibo", "Pizza più di Sushi · Mare più di Montagna"))
            coVerify { people.upsertPerson(match { it.interests == expected }) }
        }

    @Test
    fun `a failed history read fails the save after queueing the answers, and leaves the person alone`() =
        runTest {
            gameAnswers.failReads = true
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            val result = runCatching { useCase("p", listOf(answer("x", "qq-1", "f", at = 1)), notesBlock = "Blocco") }

            assertTrue(result.isFailure)
            assertEquals(setOf("x"), gameAnswers.stored.keys)
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }

    @Test
    fun `a retried save rewrites the same answers and does not append the notes block twice`() =
        runTest {
            var person = Person(id = "p", firstName = "Ada", lastName = "", notes = "Ama il jazz.")
            coEvery { people.getPerson("p") } answers { person }
            coEvery { people.upsertPerson(any()) } answers {
                person = firstArg()
                person.id
            }
            val answers = listOf(answer("stable", "q36-01", null, at = 1))
            val block = "36 domande, 3 dicembre 2026\n1. Sì"

            useCase("p", answers, notesBlock = block)
            useCase("p", answers, notesBlock = block)

            assertEquals(setOf("stable"), gameAnswers.stored.keys)
            assertEquals("Ama il jazz.\n\n$block", person.notes)
            coVerify(exactly = 1) { people.upsertPerson(any()) }
        }

    @Test
    fun `the notes block is appended after the existing notes`() =
        runTest {
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "", notes = "Ama il jazz.\n")

            useCase("p", listOf(answer("x", "q36-01", null, at = 1)), notesBlock = "36 domande, 3 dicembre 2026\n1. Sì")

            coVerify { people.upsertPerson(match { it.notes == "Ama il jazz.\n\n36 domande, 3 dicembre 2026\n1. Sì" }) }
        }

    @Test
    fun `the notes block becomes the notes when there were none`() =
        runTest {
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            useCase("p", emptyList(), notesBlock = "  Blocco  ")

            coVerify { people.upsertPerson(match { it.notes == "Blocco" }) }
            assertTrue(gameAnswers.saveCalls.isEmpty())
        }

    @Test
    fun `the person is not rewritten when nothing changes`() =
        runTest {
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            useCase("p", listOf(answer("x", "qq-1", null, at = 1)), notesBlock = null)

            assertEquals(1, gameAnswers.saveCalls.size)
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }

    @Test
    fun `an answer of another person is refused before anything is written`() =
        runTest {
            val result = runCatching { useCase("q", listOf(answer("x", "qq-1", "f", at = 1)), notesBlock = null) }

            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            assertTrue(gameAnswers.saveCalls.isEmpty())
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }
}
