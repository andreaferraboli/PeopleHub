package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Interest
import com.peoplehub.core.domain.util.GameProjection
import com.peoplehub.feature.games.deck.PortraitCard
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PortraitRulesTest {
    private val italian =
        PortraitCard(
            id = "pr-001",
            category = "Coppia · Cura",
            prompt = "Come vorresti passare il primo quarto d’ora a casa?",
            subject = "Primi minuti al rientro",
            options = listOf("Una tazza di tè", "Una passeggiata", "Un po’ di silenzio"),
        )
    private val english =
        italian.copy(
            prompt = "How would you spend your first fifteen minutes at home?",
            subject = "First minutes back home",
            options = listOf("A cup of tea", "A walk", "A moment of quiet"),
        )

    @Test
    fun `a single hidden clue matches only the exact choice`() {
        val rules = PortraitRules(GameType.INDIZI)

        assertEquals(GameOutcome.MATCH, rules.score(italian, "0", "0"))
        assertEquals(GameOutcome.MISS, rules.score(italian, "0", "1"))
        assertEquals(GameOutcome.MISS, rules.score(italian, "0", "3"))
    }

    @Test
    fun `a ranking is close only when the first priority matches`() {
        val rules = PortraitRules(GameType.PRIORITA)

        assertEquals(GameOutcome.MATCH, rules.score(italian, "2,0", "2,0"))
        assertEquals(GameOutcome.CLOSE, rules.score(italian, "2,0", "2,1"))
        assertEquals(GameOutcome.MISS, rules.score(italian, "2,0", "0,2"))
        assertEquals(GameOutcome.MISS, rules.score(italian, "2,0", "2,2"))
        assertNull(rules.gameFact(italian, "2,3"))
    }

    @Test
    fun `the fifth choice is scored and saved with its canonical label`() {
        val canonical = italian.copy(options = italian.options + listOf("Una merenda", "Ascoltare un disco"))
        val translated = english.copy(options = english.options + listOf("A snack", "Play a record"))
        val clues = PortraitRules(GameType.INDIZI)
        val priorities = PortraitRules(GameType.PRIORITA)
        val scorer: Scorer = { _, real, guess -> priorities.score(translated, real, guess) }
        val guestTurn = Ritual.unlock(Ritual.shuffleDone(Ritual.start(priorities.order, listOf(true))))
        val hostTurn = Ritual.unlock(Ritual.answer(guestTurn, "4,1", scorer))
        val finished = Ritual.next(Ritual.answer(hostTurn, "4,3", scorer))
        val saved = SessionAnswers.build(priorities, listOf(translated), finished, "p1", "s1", null, 0L) { canonical }.single()

        assertEquals(GameOutcome.MATCH, clues.score(translated, "4", "4"))
        assertEquals("Primi minuti al rientro: Ascoltare un disco", clues.fact(canonical, "4"))
        assertEquals(GameOutcome.CLOSE, saved.outcome)
        assertEquals("4,1", saved.real)
        assertEquals("Primi minuti al rientro: Ascoltare un disco → Una passeggiata", saved.fact)
        assertNull(priorities.fact(canonical, "5,1"))
    }

    @Test
    fun `the ranking recap stays in English and the profile fact uses Italian labels`() {
        val rules = PortraitRules(GameType.PRIORITA)
        val cards = listOf(english)
        val scorer: Scorer = { _, real, guess -> rules.score(english, real, guess) }
        val guestTurn = Ritual.unlock(Ritual.shuffleDone(Ritual.start(rules.order, listOf(true))))
        val hostTurn = Ritual.unlock(Ritual.answer(guestTurn, "2,0", scorer))
        val finished = Ritual.next(Ritual.answer(hostTurn, "2,1", scorer))

        val answer = SessionAnswers.build(rules, cards, finished, "p1", "s1", null, 0L) { italian }.single()
        val playedAnswers = SessionAnswers.build(rules, cards, finished, "p1", "s1", null, 0L)
        val recap = Recap.build(rules, cards, playedAnswers, skipped = 0)

        assertEquals(italian.prompt, answer.prompt)
        assertEquals("Primi minuti al rientro: Un po’ di silenzio → Una tazza di tè", answer.fact)
        assertEquals(
            RecapCard(
                RecapPrompt.Text(english.prompt),
                RecapAnswer.Text("A moment of quiet → A cup of tea"),
                RecapAnswer.Text("A moment of quiet → A walk"),
            ),
            recap.close.single(),
        )
    }

    @Test
    fun `a recorded family memory reaches the profile without a guess or score`() {
        val rules = PortraitRules(GameType.ALBUM)
        val memory = PortraitCard("al-001", "Album · Oggetti", "Che cosa ti ricorda casa?", "Un oggetto di casa")
        val skipped = memory.copy(id = "al-002")
        val cards = listOf(memory, skipped)
        val started = Ritual.shuffleDone(Ritual.start(rules.order, cards.map(rules::needsGuess)))
        val recorded = Ritual.answer(started, "La scatola di latta della nonna") { _, _, _ -> error("Album has no guesses") }
        val finished = Ritual.skip(recorded)
        val answers = SessionAnswers.build(rules, cards, finished, "p1", "s1", null, 0L)
        val answer = answers.single()

        assertEquals(RitualPhase.Finished, finished.phase)
        assertEquals(memory.id, answer.itemId)
        assertNull(answer.guess)
        assertNull(answer.outcome)
        assertNull(SessionAnswers.knowPercent(answers))
        assertTrue(Recap.build(rules, cards, answers, skipped = 1).isEmpty)
        assertEquals(
            listOf(Interest("🎲 Album · Oggetti", "Un oggetto di casa: La scatola di latta della nonna")),
            GameProjection.project(emptyList(), answers),
        )
    }
}
