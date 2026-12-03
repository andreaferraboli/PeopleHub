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
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameUseCasesTest {
    private val gameAnswers = mockk<GameAnswerRepository>(relaxed = true)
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
            every { gameAnswers.observeForPerson("p") } returns flowOf(listOf(answer("old", "qq-1", "Mare più di Montagna", at = 1)))
            coEvery { people.getPerson("p") } returns
                Person(id = "p", firstName = "Ada", lastName = "", interests = listOf(Interest("A", "1")))
            val saved = slot<List<GameAnswer>>()
            coEvery { gameAnswers.saveAll(capture(saved)) } returns Unit

            useCase("p", listOf(answer("", "qq-2", "Pizza più di Sushi", at = 2)), notesBlock = null)

            val stored = saved.captured.single()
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
    fun `the notes block is appended after the existing notes`() =
        runTest {
            every { gameAnswers.observeForPerson("p") } returns flowOf(emptyList())
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "", notes = "Ama il jazz.\n")

            useCase("p", listOf(answer("x", "q36-01", null, at = 1)), notesBlock = "36 domande, 3 dicembre 2026\n1. Sì")

            coVerify { people.upsertPerson(match { it.notes == "Ama il jazz.\n\n36 domande, 3 dicembre 2026\n1. Sì" }) }
        }

    @Test
    fun `the notes block becomes the notes when there were none`() =
        runTest {
            every { gameAnswers.observeForPerson("p") } returns flowOf(emptyList())
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            useCase("p", emptyList(), notesBlock = "  Blocco  ")

            coVerify { people.upsertPerson(match { it.notes == "Blocco" }) }
            coVerify(exactly = 0) { gameAnswers.saveAll(any()) }
        }

    @Test
    fun `the person is not rewritten when nothing changes`() =
        runTest {
            every { gameAnswers.observeForPerson("p") } returns flowOf(emptyList())
            coEvery { people.getPerson("p") } returns Person(id = "p", firstName = "Ada", lastName = "")

            useCase("p", listOf(answer("x", "qq-1", null, at = 1)), notesBlock = null)

            coVerify(exactly = 1) { gameAnswers.saveAll(any()) }
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }

    @Test
    fun `an answer of another person is refused before anything is written`() =
        runTest {
            val result = runCatching { useCase("q", listOf(answer("x", "qq-1", "f", at = 1)), notesBlock = null) }

            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            coVerify(exactly = 0) { gameAnswers.saveAll(any()) }
            coVerify(exactly = 0) { people.upsertPerson(any()) }
        }
}
