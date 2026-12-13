package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameFact
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Interest
import com.peoplehub.core.domain.util.GameProjection
import com.peoplehub.core.domain.util.TrentaseiNotes
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.ZoneOffset

/**
 * The games played in English save what the Italian deck says (category, prompt, fact), so the same card
 * played in Italian and in English is one card in the interests and one line in the notes.
 */
class CrossLanguageAnswersTest {
    private val pairIt =
        QuestoQuelloPair(id = "qq-001", category = "Cibo", a = QuestoQuelloChoice("Pizza"), b = QuestoQuelloChoice("Sushi"))
    private val pairEn = pairIt.copy(a = QuestoQuelloChoice("Pizza (en)"), b = QuestoQuelloChoice("Sushi (en)"))

    private val questionIt =
        TrentaseiQuestion(id = "q36-01", number = 1, set = 1, forMale = "Chi inviteresti?", forFemale = "Chi inviteresti, lei?")
    private val questionEn = questionIt.copy(forMale = "Who would you invite?", forFemale = "Who would you invite, her?")

    private val cardIt =
        PiuMenoCard(id = "pm-001", category = "Carattere", forMale = "Lei ride", forFemale = "Lui ti fa ridere", trait = "ti fa ridere")
    private val cardEn = cardIt.copy(forMale = "She makes you laugh", forFemale = "He makes you laugh", trait = "makes you laugh")

    /** Questo o quello on one pair: the person answers [real], Andrea guesses [guess]. */
    private fun questoQuello(
        real: String,
        guess: String,
    ): RitualState {
        val scorer: Scorer = { _, r, g -> QuestoQuelloRules.score(pairIt, r, g) }
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(QuestoQuelloRules.order, listOf(true))))
        s = Ritual.answer(s, real, scorer)
        s = Ritual.unlock(s)
        return Ritual.answer(s, guess, scorer)
    }

    /** One card played in turns per card, left after the guess: the person answered [real]. */
    private fun perCard(
        order: TurnOrder,
        real: String,
        guess: String,
    ): RitualState {
        val scorer: Scorer = { _, _, _ -> null }
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(order, listOf(true))))
        s = Ritual.answer(s, real, scorer)
        s = Ritual.unlock(s)
        return Ritual.finish(Ritual.answer(s, guess, scorer))
    }

    private fun <C> build(
        rules: GameRules<C>,
        played: C,
        italian: C,
        state: RitualState,
        sessionId: String,
        startedAt: Long,
        gender: Gender? = Gender.FEMALE,
    ): GameAnswer =
        SessionAnswers
            .build(rules, listOf(played), state, "p1", sessionId, gender, startedAt, canonical = { italian })
            .single()

    @Test
    fun `an answer to an English card saves the Italian category, prompt and fact`() {
        val qq = build(QuestoQuelloRules, pairEn, pairIt, questoQuello(QuestoQuelloRules.B, QuestoQuelloRules.B), "s1", 0L)
        assertEquals("qq-001", qq.itemId)
        assertEquals("Cibo", qq.category)
        assertEquals("Pizza o Sushi?", qq.prompt)
        assertEquals("Sushi più di Pizza", qq.fact)

        val pm = build(PiuMenoRules, cardEn, cardIt, perCard(PiuMenoRules.order, PiuMenoRules.MORE, PiuMenoRules.LESS), "s1", 0L)
        assertEquals("Più o meno · Carattere", pm.category)
        assertEquals("Lui ti fa ridere", pm.prompt)
        assertEquals("Più: ti fa ridere", pm.fact)
    }

    @Test
    fun `the end screen facts are worded from the card played, the saved fact from the Italian one`() {
        val state = questoQuello(QuestoQuelloRules.B, QuestoQuelloRules.B)

        assertEquals(
            listOf(GameFact.Prefers(chosen = "Sushi (en)", other = "Pizza (en)")),
            SessionAnswers.facts(QuestoQuelloRules, listOf(pairEn), state),
        )
        assertEquals(
            "Sushi più di Pizza",
            build(QuestoQuelloRules, pairEn, pairIt, state, "s1", 0L).fact,
        )
        assertEquals(QuestoQuelloRules.fact(pairIt, QuestoQuelloRules.B), GameFact.Prefers("Sushi", "Pizza").saved)

        val pm = perCard(PiuMenoRules.order, PiuMenoRules.MORE, PiuMenoRules.LESS)
        assertEquals(listOf(GameFact.More("makes you laugh")), SessionAnswers.facts(PiuMenoRules, listOf(cardEn), pm))
        assertEquals("Più: ti fa ridere", build(PiuMenoRules, cardEn, cardIt, pm, "s1", 0L).fact)
    }

    @Test
    fun `the recap of Questo o quello gives the two sides played, the saved prompt stays Italian`() {
        assertEquals(RecapPrompt.Choice("Pizza (en)", "Sushi (en)"), QuestoQuelloRules.recapPrompt(pairEn, "Pizza o Sushi?"))
        assertEquals("Pizza o Sushi?", QuestoQuelloRules.prompt(pairIt, Gender.FEMALE))
        assertEquals(RecapPrompt.Text("Lei ride"), PiuMenoRules.recapPrompt(cardEn.copy(forFemale = "Lei ride"), "Lei ride"))
    }

    @Test
    fun `the spoken answer is shown as a word and saved as the Italian text`() {
        assertEquals(RecapAnswer.Word(AnswerWord.SPOKEN), TrentaseiRules.answerLabel(questionEn, TrentaseiRules.SPOKEN))
        val answer =
            build(TrentaseiRules, questionEn, questionIt, perCard(TrentaseiRules.order, TrentaseiRules.SPOKEN, "Einstein"), "s1", 0L)
        assertEquals("(detta a voce)", answer.real)
    }

    @Test
    fun `a free answer given in English is saved as typed, under the Italian question in the person's gender`() {
        val answer = build(TrentaseiRules, questionEn, questionIt, perCard(TrentaseiRules.order, "My grandmother", "Einstein"), "s1", 0L)

        assertEquals("Chi inviteresti, lei?", answer.prompt)
        assertEquals("36 domande · Set I", answer.category)
        assertEquals("My grandmother", answer.real)
        assertEquals("Einstein", answer.guess)
    }

    @Test
    fun `without a canonical card the answer is built from the card played`() {
        val answer =
            SessionAnswers
                .build(QuestoQuelloRules, listOf(pairIt), questoQuello(QuestoQuelloRules.A, QuestoQuelloRules.A), "p1", "s1", null, 0L)
                .single()

        assertEquals("Pizza o Sushi?", answer.prompt)
        assertEquals("Pizza più di Sushi", answer.fact)
    }

    @Test
    fun `the same pair played in Italian then in English is one Italian fact in the interests, the latest`() {
        val italian = build(QuestoQuelloRules, pairIt, pairIt, questoQuello(QuestoQuelloRules.A, QuestoQuelloRules.A), "s1", 10L)
        val english = build(QuestoQuelloRules, pairEn, pairIt, questoQuello(QuestoQuelloRules.B, QuestoQuelloRules.A), "s2", 1_000L)

        val interests = GameProjection.project(listOf(Interest("Musica", "Jazz")), listOf(italian, english))

        assertEquals(listOf(Interest("Musica", "Jazz"), Interest("🎲 Cibo", "Sushi più di Pizza")), interests)
    }

    @Test
    fun `the same pair played in English then in Italian keeps the Italian answer, the latest`() {
        val english = build(QuestoQuelloRules, pairEn, pairIt, questoQuello(QuestoQuelloRules.B, QuestoQuelloRules.A), "s1", 10L)
        val italian = build(QuestoQuelloRules, pairIt, pairIt, questoQuello(QuestoQuelloRules.A, QuestoQuelloRules.A), "s2", 1_000L)

        val interests = GameProjection.project(emptyList(), listOf(english, italian))

        assertEquals(listOf(Interest("🎲 Cibo", "Pizza più di Sushi")), interests)
    }

    @Test
    fun `the same question answered in Italian then in English is one Italian line in the notes, with the latest answer`() {
        val italian = build(TrentaseiRules, questionIt, questionIt, perCard(TrentaseiRules.order, "Mia nonna", "Einstein"), "s1", 10L)
        val day = 86_400_000L
        val english = build(TrentaseiRules, questionEn, questionIt, perCard(TrentaseiRules.order, "My grandfather", "Einstein"), "s2", day)

        val notes = TrentaseiNotes.rebuild("", listOf(italian, english), mapOf("q36-01" to 1), ZoneOffset.UTC)

        assertEquals("${TrentaseiNotes.HEADER}\n1. Chi inviteresti, lei? (2 gennaio 1970): My grandfather", notes)
    }
}
