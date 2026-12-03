package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Gender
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

    /** One Più/Meno turn: the person answers [real], Andrea guesses [guess], then the reveal is left. */
    private fun RitualState.perCardTurn(
        real: String,
        guess: String,
        scorer: Scorer,
    ): RitualState {
        var s = Ritual.unlock(this)
        s = Ritual.answer(s, real, scorer)
        s = Ritual.unlock(s)
        s = Ritual.answer(s, guess, scorer)
        return Ritual.next(s)
    }

    @Test
    fun `cards are grouped by outcome in play order with readable answers, skipped ones only counted`() {
        val scorer = scorerOf(PiuMenoRules, pm)
        var s = Ritual.shuffleDone(Ritual.start(PiuMenoRules.order, pm.map(PiuMenoRules::needsGuess)))
        s = s.perCardTurn(PiuMenoRules.MORE, PiuMenoRules.MORE, scorer)
        s = s.perCardTurn(PiuMenoRules.NEUTRAL, PiuMenoRules.MORE, scorer)
        s = Ritual.skip(Ritual.unlock(s))
        s = s.perCardTurn(PiuMenoRules.LESS, PiuMenoRules.MORE, scorer)
        assertEquals(RitualPhase.Finished, s.phase)

        val recap = Recap.build(PiuMenoRules, pm, s, Gender.FEMALE)

        assertEquals(listOf(RecapCard("Lei 1", "Più", "Più")), recap.matched)
        assertEquals(listOf(RecapCard("Lei 2", "Indifferente", "Più")), recap.close)
        assertEquals(listOf(RecapCard("Lei 4", "Meno", "Più")), recap.missed)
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

        val recap = Recap.build(QuestoQuelloRules, pairs, s, gender = null)

        assertEquals(listOf(RecapCard("Pizza o Sushi?", "Pizza", "Pizza")), recap.matched)
        assertEquals(listOf(RecapCard("Mare o Montagna?", "Montagna", null)), recap.missed)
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

        val recap = Recap.build(TrentaseiRules, questions, s, Gender.MALE)

        assertEquals(listOf(RecapCard(TrentaseiRules.shortQuestion(long), "La scuola", "Lo sport")), recap.close)
        val prompt = recap.close.single().prompt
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

        val recap = Recap.build(QuestoQuelloRules, pairs, Ritual.finish(s), gender = null)

        assertTrue(recap.isEmpty)
        assertEquals(0, recap.skipped)
    }

    @Test
    fun `answer codes become labels, unknown codes and free text stay as they are`() {
        assertEquals("Più", PiuMenoRules.answerLabel(pm[0], PiuMenoRules.MORE))
        assertEquals("Indifferente", PiuMenoRules.answerLabel(pm[0], PiuMenoRules.NEUTRAL))
        assertEquals("Meno", PiuMenoRules.answerLabel(pm[0], PiuMenoRules.LESS))
        assertEquals("Pizza", QuestoQuelloRules.answerLabel(pairs[0], QuestoQuelloRules.A))
        assertEquals("Sushi", QuestoQuelloRules.answerLabel(pairs[0], QuestoQuelloRules.B))
        assertEquals("Sì", RegaliRules.answerLabel(gift, RegaliRules.YES))
        assertEquals("No", RegaliRules.answerLabel(gift, RegaliRules.NO))
        assertEquals("Forse", RegaliRules.answerLabel(gift, RegaliRules.MAYBE))
        assertEquals("boh", RegaliRules.answerLabel(gift, "boh"))
        val question = TrentaseiQuestion(id = "q36-01", number = 1, set = 1, forMale = "a", forFemale = "b")
        assertEquals("Roma", TrentaseiRules.answerLabel(question, "Roma"))
        assertEquals(TrentaseiRules.SPOKEN, TrentaseiRules.answerLabel(question, TrentaseiRules.SPOKEN))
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
