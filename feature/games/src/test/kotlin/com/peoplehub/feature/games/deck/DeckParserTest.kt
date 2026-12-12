package com.peoplehub.feature.games.deck

import com.peoplehub.core.domain.model.Gender
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DeckParserTest {
    @Test
    fun `parses piu meno cards and drops invalid and duplicated ids`() {
        val json =
            """
            { "version": 1, "extra": "ignored", "cards": [
              { "id": "pm-001", "category": "Carattere", "emoji": "😂",
                "forMale": "La tua fidanzata ti fa ridere", "forFemale": "Il tuo fidanzato ti fa ridere",
                "trait": "ti fa ridere", "spicy": false },
              { "id": "pm-001", "category": "Doppia", "forMale": "x", "forFemale": "y", "trait": "z" },
              { "id": "", "category": "Vuota", "forMale": "x", "forFemale": "y", "trait": "z" },
              { "id": "pm-002", "category": "Intimità", "forMale": "a", "forFemale": "b", "trait": "c", "spicy": true }
            ] }
            """.trimIndent()

        val deck = DeckParser.parsePiuMeno(json).getOrThrow()

        assertEquals(listOf("pm-001", "pm-002"), deck.cards.map { it.id })
        assertEquals("Carattere", deck.cards[0].category)
        assertTrue(deck.cards[1].spicy)
    }

    @Test
    fun `parses questo o quello pairs`() {
        val json =
            """
            { "version": 1, "pairs": [
              { "id": "qq-001", "category": "Cibo", "a": { "label": "Pizza", "emoji": "🍕" },
                "b": { "label": "Sushi", "emoji": "🍣" }, "spicy": false }
            ] }
            """.trimIndent()

        val pair =
            DeckParser
                .parseQuestoQuello(json)
                .getOrThrow()
                .pairs
                .single()

        assertEquals("Pizza", pair.a.label)
        assertEquals("🍣", pair.b.emoji)
        assertFalse(pair.spicy)
    }

    @Test
    fun `parses the 36 questions in number order with activities and timers`() {
        val json =
            """
            { "version": 1, "questions": [
              { "id": "q36-11", "number": 11, "set": 1, "kind": "activity", "timerSeconds": 240,
                "forMale": "Racconta la tua vita", "forFemale": "Racconta la tua vita" },
              { "id": "q36-01", "number": 1, "set": 1, "kind": "guess", "timerSeconds": null,
                "forMale": "Chi inviteresti a cena?", "forFemale": "Chi inviteresti a cena?" }
            ] }
            """.trimIndent()

        val questions = DeckParser.parseTrentasei(json).getOrThrow().questions

        assertEquals(listOf(1, 11), questions.map { it.number })
        assertFalse(questions[0].isActivity)
        assertTrue(questions[1].isActivity)
        assertEquals(240, questions[1].timerSeconds)
    }

    @Test
    fun `parses gifts`() {
        val json =
            """
            { "version": 1, "gifts": [
              { "id": "rg-001", "category": "Esperienze", "emoji": "🎟️", "title": "Biglietti per il concerto", "spicy": false }
            ] }
            """.trimIndent()

        val gift =
            DeckParser
                .parseRegali(json)
                .getOrThrow()
                .gifts
                .single()

        assertEquals("rg-001", gift.id)
        assertEquals("Biglietti per il concerto", gift.title)
    }

    @Test
    fun `malformed json is a failure, not an exception`() {
        assertTrue(DeckParser.parsePiuMeno("{ not json").isFailure)
        assertTrue(DeckParser.parseRegali("""{ "gifts": [ { "id": "x" } ] }""").isFailure)
    }

    @Test
    fun `gendered text follows the person answering`() {
        assertEquals("lei", gendered(Gender.FEMALE, forMale = "lui", forFemale = "lei"))
        assertEquals("lui", gendered(Gender.MALE, forMale = "lui", forFemale = "lei"))
        assertEquals("lui", gendered(null, forMale = "lui", forFemale = "lei"))
    }
}
