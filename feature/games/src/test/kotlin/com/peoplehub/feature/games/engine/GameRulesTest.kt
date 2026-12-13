package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.feature.games.deck.GiftCard
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameRulesTest {
    private val pm =
        PiuMenoCard(
            id = "pm-001",
            category = "Carattere",
            forMale = "La tua fidanzata ti fa ridere",
            forFemale = "Il tuo fidanzato ti fa ridere",
            trait = "ti fa ridere",
        )
    private val qq =
        QuestoQuelloPair(
            id = "qq-001",
            category = "Cibo",
            a = QuestoQuelloChoice("Pizza", "🍕"),
            b = QuestoQuelloChoice("Sushi", "🍣"),
        )
    private val gift = GiftCard(id = "rg-001", category = "Esperienze", title = "Biglietti per il concerto")
    private val q1 = TrentaseiQuestion(id = "q36-01", number = 1, set = 1, forMale = "Lui?", forFemale = "Lei?")
    private val q11 =
        TrentaseiQuestion(
            id = "q36-11",
            number = 11,
            set = 1,
            kind = TrentaseiQuestion.KIND_ACTIVITY,
            timerSeconds = 240,
            forMale = "Racconta",
            forFemale = "Racconta",
        )

    @Test
    fun `piu meno - equal is a match, adjacent close, opposite a miss`() {
        assertEquals(GameOutcome.MATCH, PiuMenoRules.score(pm, "piu", "piu"))
        assertEquals(GameOutcome.CLOSE, PiuMenoRules.score(pm, "piu", "indiff"))
        assertEquals(GameOutcome.CLOSE, PiuMenoRules.score(pm, "indiff", "meno"))
        assertEquals(GameOutcome.MISS, PiuMenoRules.score(pm, "meno", "piu"))
    }

    @Test
    fun `piu meno - facts and category, neutral not projected, gendered prompt`() {
        assertEquals("Più: ti fa ridere", PiuMenoRules.fact(pm, "piu"))
        assertEquals("Meno: ti fa ridere", PiuMenoRules.fact(pm, "meno"))
        assertNull(PiuMenoRules.fact(pm, "indiff"))
        assertEquals("Più o meno · Carattere", PiuMenoRules.category(pm))
        assertEquals("Partner · Romanticismo", PiuMenoRules.category(pm.copy(category = "Romanticismo")))
        assertEquals("Partner · Piccante", PiuMenoRules.category(pm.copy(category = "Piccante", spicy = true)))
        assertEquals("Il tuo fidanzato ti fa ridere", PiuMenoRules.prompt(pm, Gender.FEMALE))
    }

    @Test
    fun `piu meno - plays by block like questo o quello and the gifts, the 36 questions per card`() {
        assertEquals(TurnOrder.BLOCK, PiuMenoRules.order)
        assertEquals(TurnOrder.BLOCK, QuestoQuelloRules.order)
        assertEquals(TurnOrder.BLOCK, RegaliRules.order)
        assertEquals(TurnOrder.PER_CARD, TrentaseiRules.order)
    }

    @Test
    fun `piu meno by block - every vote, then every guess, then the reveals with match, close and miss`() {
        val cards = listOf(pm, pm.copy(id = "pm-002"), pm.copy(id = "pm-003"))
        val scorer: Scorer = { i, real, guess -> PiuMenoRules.score(cards[i], real, guess) }
        var s = Ritual.shuffleDone(Ritual.start(PiuMenoRules.order, cards.map(PiuMenoRules::needsGuess)))
        assertEquals(RitualPhase.HandOff(Player.PERSON, 0), s.phase)
        s = Ritual.unlock(s)
        listOf(PiuMenoRules.MORE, PiuMenoRules.NEUTRAL, PiuMenoRules.LESS).forEach { s = Ritual.answer(s, it, scorer) }
        // Nothing is revealed before Andrea has guessed every card.
        assertEquals(RitualPhase.HandOff(Player.ANDREA, 0), s.phase)
        assertTrue(s.items.all { it.guess == null && it.outcome == null })
        s = Ritual.unlock(s)
        listOf(PiuMenoRules.MORE, PiuMenoRules.LESS, PiuMenoRules.MORE).forEach { s = Ritual.answer(s, it, scorer) }
        assertEquals(RitualPhase.Reveal(0), s.phase)
        assertEquals(listOf(GameOutcome.MATCH, GameOutcome.CLOSE, GameOutcome.MISS), s.items.map { it.outcome })
        s = Ritual.next(s)
        assertEquals(RitualPhase.Reveal(1), s.phase)
        s = Ritual.next(s)
        assertEquals(RitualPhase.Reveal(2), s.phase)
        s = Ritual.next(s)
        assertEquals(RitualPhase.Finished, s.phase)
        assertEquals(1.5, s.score)
    }

    @Test
    fun `questo o quello - match or miss, fact names the pick first`() {
        assertEquals(GameOutcome.MATCH, QuestoQuelloRules.score(qq, "a", "a"))
        assertEquals(GameOutcome.MISS, QuestoQuelloRules.score(qq, "a", "b"))
        assertEquals("Sushi più di Pizza", QuestoQuelloRules.fact(qq, "b"))
        assertEquals("Pizza più di Sushi", QuestoQuelloRules.fact(qq, "a"))
        assertEquals("Cibo", QuestoQuelloRules.category(qq))
    }

    @Test
    fun `regali - maybe against yes or no is close, yes against no a miss`() {
        assertEquals(GameOutcome.MATCH, RegaliRules.score(gift, "maybe", "maybe"))
        assertEquals(GameOutcome.CLOSE, RegaliRules.score(gift, "maybe", "no"))
        assertEquals(GameOutcome.CLOSE, RegaliRules.score(gift, "yes", "maybe"))
        assertEquals(GameOutcome.MISS, RegaliRules.score(gift, "yes", "no"))
        assertEquals("Sì: Biglietti per il concerto", RegaliRules.fact(gift, "yes"))
        assertEquals("No: Biglietti per il concerto", RegaliRules.fact(gift, "no"))
        assertNull(RegaliRules.fact(gift, "maybe"))
        assertEquals("Regali", RegaliRules.category(gift))
    }

    @Test
    fun `trentasei - judged by the person, no facts, activities without guess`() {
        assertNull(TrentaseiRules.score(q1, "a", "b"))
        assertNull(TrentaseiRules.fact(q1, "a"))
        assertTrue(TrentaseiRules.needsGuess(q1))
        assertFalse(TrentaseiRules.needsGuess(q11))
        assertEquals("36 domande · Set I", TrentaseiRules.category(q1))
    }

    @Test
    fun `session answers - answered cards, the one still waiting for a guess without it, with facts, ordered stamps`() {
        val cards = listOf(pm, pm.copy(id = "pm-002", trait = "cucina"), pm.copy(id = "pm-003"))
        var s = Ritual.unlock(Ritual.shuffleDone(Ritual.start(PiuMenoRules.order, cards.map(PiuMenoRules::needsGuess))))
        val scorer: Scorer = { i, real, guess -> PiuMenoRules.score(cards[i], real, guess) }
        // Block order: the person votes every card, then Andrea guesses the first two and leaves the game.
        s = Ritual.answer(s, "piu", scorer)
        s = Ritual.answer(s, "meno", scorer)
        s = Ritual.answer(s, "piu", scorer)
        assertEquals(RitualPhase.HandOff(Player.ANDREA, 0), s.phase)
        s = Ritual.unlock(s)
        s = Ritual.answer(s, "indiff", scorer)
        s = Ritual.answer(s, "meno", scorer)
        assertEquals(RitualPhase.Answer(Player.ANDREA, 2), s.phase)

        val answers =
            SessionAnswers.build(PiuMenoRules, cards, s, "p1", "sess", Gender.MALE, startedAt = 1_000L)

        // The third card was answered by the person but not guessed yet: saved anyway, without guess and outcome.
        assertEquals(listOf("pm-001", "pm-002", "pm-003"), answers.map { it.itemId })
        assertEquals(listOf(GameOutcome.CLOSE, GameOutcome.MATCH, null), answers.map { it.outcome })
        assertEquals(listOf("indiff", "meno", null), answers.map { it.guess })
        assertEquals(listOf("Più: ti fa ridere", "Meno: cucina", "Più: ti fa ridere"), answers.map { it.fact })
        assertEquals(listOf(1_000L, 1_001L, 1_002L), answers.map { it.at })
        assertTrue(answers.all { it.sessionId == "sess" && it.personId == "p1" && it.game == GameType.PIU_MENO })
        assertEquals("La tua fidanzata ti fa ridere", answers[0].prompt)
    }

    @Test
    fun `know percent uses the latest answer per card`() {
        fun answer(
            item: String,
            outcome: GameOutcome?,
            at: Long,
        ) = GameAnswer(
            personId = "p",
            sessionId = "s",
            game = GameType.REGALI,
            itemId = item,
            category = "Regali",
            prompt = "",
            real = "yes",
            guess = "yes",
            outcome = outcome,
            fact = null,
            at = at,
        )
        assertNull(SessionAnswers.knowPercent(emptyList()))
        val answers =
            listOf(
                answer("a", GameOutcome.MISS, 1),
                answer("a", GameOutcome.MATCH, 2),
                answer("b", GameOutcome.CLOSE, 3),
                answer("c", null, 4),
            )
        assertEquals(75, SessionAnswers.knowPercent(answers))
    }
}
