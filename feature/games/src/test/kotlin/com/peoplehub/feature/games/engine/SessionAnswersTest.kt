package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class SessionAnswersTest {
    private val pairs =
        (1..3).map {
            QuestoQuelloPair(id = "qq-00$it", category = "Cibo", a = QuestoQuelloChoice("A$it"), b = QuestoQuelloChoice("B$it"))
        }
    private val scorer: Scorer = { i, real, guess -> QuestoQuelloRules.score(pairs[i], real, guess) }

    /** Questo o quello: the person answers every pair, Andrea guesses only the first, then they leave. */
    private fun leftAfterFirstGuess(): RitualState {
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(QuestoQuelloRules.order, pairs.map(QuestoQuelloRules::needsGuess))))
        s = Ritual.answer(s, QuestoQuelloRules.A, scorer)
        s = Ritual.answer(s, QuestoQuelloRules.B, scorer)
        s = Ritual.answer(s, QuestoQuelloRules.A, scorer)
        s = Ritual.unlock(s)
        s = Ritual.answer(s, QuestoQuelloRules.A, scorer)
        return Ritual.finish(s)
    }

    private fun build(
        state: RitualState,
        sessionId: String = "sess",
    ) = SessionAnswers.build(QuestoQuelloRules, pairs, state, "p1", sessionId, gender = null, startedAt = 10L)

    @Test
    fun `ids are stable for a match and card, so saving again rewrites the same documents`() {
        val state = leftAfterFirstGuess()

        val first = build(state)
        val again = build(state)

        assertEquals(first.map { it.id }, again.map { it.id })
        assertEquals(first, again)
        assertTrue(first.all { UUID.fromString(it.id).toString() == it.id })
        assertEquals(first.size, first.map { it.id }.toSet().size)
        assertEquals(SessionAnswers.answerId("sess", "qq-001"), first[0].id)
    }

    @Test
    fun `another match gets other ids for the same cards`() {
        val state = leftAfterFirstGuess()

        val a = build(state, sessionId = "s1").map { it.id }
        val b = build(state, sessionId = "s2").map { it.id }

        assertTrue(a.none { it in b })
        assertNotEquals(SessionAnswers.answerId("s1", "qq-001"), SessionAnswers.answerId("s1", "qq-002"))
    }

    @Test
    fun `leaving half way saves the cards the person answered, without guess or outcome when Andrea had not guessed`() {
        val answers = build(leftAfterFirstGuess())

        assertEquals(listOf("qq-001", "qq-002", "qq-003"), answers.map { it.itemId })
        assertEquals(listOf(QuestoQuelloRules.A, null, null), answers.map { it.guess })
        assertEquals(listOf(GameOutcome.MATCH, null, null), answers.map { it.outcome })
        assertEquals(listOf("A1 più di B1", "B2 più di A2", "A3 più di B3"), answers.map { it.fact })
    }

    @Test
    fun `skipped cards and cards not reached are not saved`() {
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(QuestoQuelloRules.order, pairs.map(QuestoQuelloRules::needsGuess))))
        s = Ritual.answer(s, QuestoQuelloRules.A, scorer)
        s = Ritual.skip(s)
        s = Ritual.finish(s)

        val answers = build(s)

        assertEquals(listOf("qq-001"), answers.map { it.itemId })
        assertNull(answers.single().guess)
    }

    @Test
    fun `36 questions left at an unjudged reveal keep the guess, without an outcome`() {
        val questions = listOf(TrentaseiQuestion(id = "q36-01", number = 1, set = 1, forMale = "Lui?", forFemale = "Lei?"))
        val judged: Scorer = { _, _, _ -> null }
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(TrentaseiRules.order, questions.map(TrentaseiRules::needsGuess))))
        s = Ritual.answer(Ritual.unlock(Ritual.answer(s, "Il mare", judged)), "La montagna", judged)
        s = Ritual.finish(s)

        val answer = SessionAnswers.build(TrentaseiRules, questions, s, "p1", "sess", gender = null, startedAt = 0L).single()

        assertEquals("Il mare", answer.real)
        assertEquals("La montagna", answer.guess)
        assertNull(answer.outcome)
        assertNull(answer.fact)
    }
}
