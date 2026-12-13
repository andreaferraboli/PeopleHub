package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.util.TrentaseiNotes
import com.peoplehub.feature.games.deck.GiftCard
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameRecapTest {
    private val pm =
        (1..4).map {
            PiuMenoCard(id = "pm-00$it", category = "Carattere", forMale = "Lui $it", forFemale = "Lei $it", trait = "tratto $it")
        }
    private val pairs =
        listOf(
            QuestoQuelloPair(id = "qq-001", category = "Cibo", a = QuestoQuelloChoice("Pizza"), b = QuestoQuelloChoice("Sushi")),
            QuestoQuelloPair(id = "qq-002", category = "Viaggi", a = QuestoQuelloChoice("Mare"), b = QuestoQuelloChoice("Montagna")),
        )
    private val gift = GiftCard(id = "rg-001", category = "Esperienze", title = "Biglietti per il concerto")

    private fun <C> scorerOf(
        rules: GameRules<C>,
        cards: List<C>,
    ): Scorer = { i, real, guess -> rules.score(cards[i], real, guess) }

    /** The recap as the ViewModel builds it: from the answers to save plus the skipped count. */
    private fun <C> recapOf(
        rules: GameRules<C>,
        cards: List<C>,
        state: RitualState,
        gender: Gender?,
    ): GameRecap {
        val answers = SessionAnswers.build(rules, cards, state, "person", "session", gender, startedAt = 0L)
        return Recap.build(rules, cards, answers, skipped = state.items.count { it.skipped })
    }

    private fun answer(
        itemId: String,
        real: String?,
        guess: String?,
        outcome: GameOutcome?,
        prompt: String = itemId,
    ) = GameAnswer(
        personId = "person",
        sessionId = "session",
        game = GameType.QUESTO_QUELLO,
        itemId = itemId,
        category = "Cibo",
        prompt = prompt,
        real = real,
        guess = guess,
        outcome = outcome,
        fact = null,
        at = 0L,
    )

    private fun word(w: AnswerWord) = RecapAnswer.Word(w)

    private fun text(t: String) = RecapAnswer.Text(t)

    /**
     * A whole Più/Meno game by block: the person votes [reals] in order (`null` = skipped), then Andrea
     * guesses [guesses] on the cards the person answered, then every reveal is left.
     */
    private fun RitualState.blockGame(
        reals: List<String?>,
        guesses: List<String>,
        scorer: Scorer,
    ): RitualState {
        var s = Ritual.unlock(this)
        reals.forEach { real -> s = if (real == null) Ritual.skip(s) else Ritual.answer(s, real, scorer) }
        s = Ritual.unlock(s)
        guesses.forEach { guess -> s = Ritual.answer(s, guess, scorer) }
        while (s.phase is RitualPhase.Reveal) s = Ritual.next(s)
        return s
    }

    @Test
    fun `cards are grouped by outcome in play order with readable answers, skipped ones only counted`() {
        val scorer = scorerOf(PiuMenoRules, pm)
        var s = Ritual.shuffleDone(Ritual.start(PiuMenoRules.order, pm.map(PiuMenoRules::needsGuess)))
        s =
            s.blockGame(
                reals = listOf(PiuMenoRules.MORE, PiuMenoRules.NEUTRAL, null, PiuMenoRules.LESS),
                guesses = List(3) { PiuMenoRules.MORE },
                scorer = scorer,
            )
        assertEquals(RitualPhase.Finished, s.phase)

        val recap = recapOf(PiuMenoRules, pm, s, Gender.FEMALE)

        assertEquals(listOf(RecapCard(RecapPrompt.Text("Lei 1"), word(AnswerWord.MORE), word(AnswerWord.MORE))), recap.matched)
        assertEquals(listOf(RecapCard(RecapPrompt.Text("Lei 2"), word(AnswerWord.NEUTRAL), word(AnswerWord.MORE))), recap.close)
        assertEquals(listOf(RecapCard(RecapPrompt.Text("Lei 4"), word(AnswerWord.LESS), word(AnswerWord.MORE))), recap.missed)
        assertEquals(1, recap.skipped)
        assertEquals(recap.close, recap.cardsOf(GameOutcome.CLOSE))
    }

    @Test
    fun `choices are shown by their label and a guess that timed out is a miss without a guess`() {
        val scorer = scorerOf(QuestoQuelloRules, pairs)
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(QuestoQuelloRules.order, pairs.map(QuestoQuelloRules::needsGuess))))
        s = Ritual.answer(s, QuestoQuelloRules.A, scorer)
        s = Ritual.answer(s, QuestoQuelloRules.B, scorer)
        s = Ritual.unlock(s)
        s = Ritual.answer(s, QuestoQuelloRules.A, scorer)
        s = Ritual.skip(s)
        s = Ritual.next(Ritual.next(s))
        assertEquals(RitualPhase.Finished, s.phase)

        val recap = recapOf(QuestoQuelloRules, pairs, s, gender = null)

        assertEquals(listOf(RecapCard(RecapPrompt.Choice("Pizza", "Sushi"), text("Pizza"), text("Pizza"))), recap.matched)
        assertEquals(listOf(RecapCard(RecapPrompt.Choice("Mare", "Montagna"), text("Montagna"), null)), recap.missed)
        assertTrue(recap.close.isEmpty())
        assertEquals(0, recap.skipped)
    }

    @Test
    fun `activities stay out, free text is kept and long questions are shortened`() {
        val long = "Se potessi cambiare qualcosa del modo in cui sei stato cresciuto, che cosa cambieresti e per quale ragione?"
        val questions =
            listOf(
                TrentaseiQuestion(id = "q36-08", number = 8, set = 1, forMale = long, forFemale = long),
                TrentaseiQuestion(
                    id = "q36-11",
                    number = 11,
                    set = 1,
                    kind = TrentaseiQuestion.KIND_ACTIVITY,
                    forMale = "Insieme",
                    forFemale = "Insieme",
                ),
            )
        val scorer = scorerOf(TrentaseiRules, questions)
        var s = Ritual.shuffleDone(Ritual.start(TrentaseiRules.order, questions.map(TrentaseiRules::needsGuess)))
        s = Ritual.answer(Ritual.unlock(s), "La scuola", scorer)
        s = Ritual.answer(Ritual.unlock(s), "Lo sport", scorer)
        s = Ritual.next(Ritual.judge(s, GameOutcome.CLOSE))
        s = Ritual.answer(s, "Fatto", scorer)
        assertEquals(RitualPhase.Finished, s.phase)

        val recap = recapOf(TrentaseiRules, questions, s, Gender.MALE)

        assertEquals(
            listOf(RecapCard(RecapPrompt.Text(TrentaseiNotes.shortQuestion(long)), text("La scuola"), text("Lo sport"))),
            recap.close,
        )
        val prompt = (recap.close.single().prompt as RecapPrompt.Text).text
        assertTrue(prompt.endsWith("…"))
        assertTrue(recap.matched.isEmpty())
        assertTrue(recap.missed.isEmpty())
        assertEquals(0, recap.skipped)
    }

    @Test
    fun `a game left before any guess has an empty recap`() {
        val scorer = scorerOf(QuestoQuelloRules, pairs)
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(QuestoQuelloRules.order, pairs.map(QuestoQuelloRules::needsGuess))))
        s = Ritual.answer(s, QuestoQuelloRules.A, scorer)
        s = Ritual.answer(s, QuestoQuelloRules.B, scorer)

        val recap = recapOf(QuestoQuelloRules, pairs, Ritual.finish(s), gender = null)

        assertTrue(recap.isEmpty)
        assertEquals(0, recap.skipped)
    }

    @Test
    fun `the recap is built from the saved answers, grouped by outcome, with labels from the deck`() {
        val answers =
            listOf(
                answer("qq-002", QuestoQuelloRules.B, QuestoQuelloRules.A, GameOutcome.MISS, prompt = "Mare o Montagna?"),
                answer("qq-001", QuestoQuelloRules.A, QuestoQuelloRules.A, GameOutcome.MATCH, prompt = "Pizza o Sushi?"),
                // Answered by the person but never guessed (a game left half way): no outcome, left out.
                answer("qq-001", QuestoQuelloRules.B, guess = null, outcome = null),
                // A card that is not in this deal: nothing to read its labels from, left out.
                answer("qq-999", QuestoQuelloRules.A, QuestoQuelloRules.A, GameOutcome.MATCH),
            )

        val recap = Recap.build(QuestoQuelloRules, pairs, answers, skipped = 3)

        assertEquals(listOf(RecapCard(RecapPrompt.Choice("Pizza", "Sushi"), text("Pizza"), text("Pizza"))), recap.matched)
        assertEquals(listOf(RecapCard(RecapPrompt.Choice("Mare", "Montagna"), text("Montagna"), text("Mare"))), recap.missed)
        assertTrue(recap.close.isEmpty())
        assertEquals(3, recap.skipped)
    }

    @Test
    fun `answers in the same group keep their play order`() {
        val scorer = scorerOf(PiuMenoRules, pm)
        var s = Ritual.shuffleDone(Ritual.start(PiuMenoRules.order, pm.map(PiuMenoRules::needsGuess)))
        s = s.blockGame(reals = List(pm.size) { PiuMenoRules.LESS }, guesses = List(pm.size) { PiuMenoRules.MORE }, scorer = scorer)
        assertEquals(RitualPhase.Finished, s.phase)

        val recap = recapOf(PiuMenoRules, pm, s, Gender.MALE)

        assertEquals(listOf("Lui 1", "Lui 2", "Lui 3", "Lui 4"), recap.missed.map { (it.prompt as RecapPrompt.Text).text })
        assertEquals(0, recap.skipped)
    }

    @Test
    fun `answer codes become fixed words or deck labels, unknown codes and free text stay as they are`() {
        assertEquals(word(AnswerWord.MORE), PiuMenoRules.answerLabel(pm[0], PiuMenoRules.MORE))
        assertEquals(word(AnswerWord.NEUTRAL), PiuMenoRules.answerLabel(pm[0], PiuMenoRules.NEUTRAL))
        assertEquals(word(AnswerWord.LESS), PiuMenoRules.answerLabel(pm[0], PiuMenoRules.LESS))
        assertEquals(text("boh"), PiuMenoRules.answerLabel(pm[0], "boh"))
        assertEquals(text("Pizza"), QuestoQuelloRules.answerLabel(pairs[0], QuestoQuelloRules.A))
        assertEquals(text("Sushi"), QuestoQuelloRules.answerLabel(pairs[0], QuestoQuelloRules.B))
        assertEquals(word(AnswerWord.YES), RegaliRules.answerLabel(gift, RegaliRules.YES))
        assertEquals(word(AnswerWord.NO), RegaliRules.answerLabel(gift, RegaliRules.NO))
        assertEquals(word(AnswerWord.MAYBE), RegaliRules.answerLabel(gift, RegaliRules.MAYBE))
        assertEquals(text("boh"), RegaliRules.answerLabel(gift, "boh"))
        val question = TrentaseiQuestion(id = "q36-01", number = 1, set = 1, forMale = "a", forFemale = "b")
        assertEquals(text("Roma"), TrentaseiRules.answerLabel(question, "Roma"))
        assertEquals(word(AnswerWord.SPOKEN), TrentaseiRules.answerLabel(question, TrentaseiRules.SPOKEN))
    }

    @Test
    fun `only the 36 questions shorten the prompt`() {
        val long = "x ".repeat(TrentaseiNotes.SHORT_QUESTION_MAX).trim()
        assertEquals(TrentaseiNotes.shortQuestion(long), TrentaseiRules.shortPrompt(long))
        assertEquals(long, PiuMenoRules.shortPrompt(long))
        assertEquals(long, QuestoQuelloRules.shortPrompt(long))
    }

    @Test
    fun `the cup follows the score, and a game with nothing judged is not teased`() {
        assertEquals(TrophyTier.GOLD, TrophyTier.of(100, 10))
        assertEquals(TrophyTier.GOLD, TrophyTier.of(TrophyTier.GOLD_FROM, 10))
        assertEquals(TrophyTier.SILVER, TrophyTier.of(TrophyTier.GOLD_FROM - 1, 10))
        assertEquals(TrophyTier.SILVER, TrophyTier.of(TrophyTier.SILVER_FROM, 10))
        assertEquals(TrophyTier.BRONZE, TrophyTier.of(TrophyTier.SILVER_FROM - 1, 10))
        assertEquals(TrophyTier.BRONZE, TrophyTier.of(TrophyTier.BRONZE_FROM, 10))
        assertEquals(TrophyTier.CONSOLATION, TrophyTier.of(TrophyTier.BRONZE_FROM - 1, 10))
        assertEquals(TrophyTier.CONSOLATION, TrophyTier.of(0, 10))
        assertEquals(TrophyTier.BRONZE, TrophyTier.of(0, 0))
    }
}
