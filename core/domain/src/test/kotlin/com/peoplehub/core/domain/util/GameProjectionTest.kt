package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Interest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GameProjectionTest {
    private fun answer(
        itemId: String,
        category: String,
        fact: String?,
        at: Long,
        game: GameType = GameType.QUESTO_QUELLO,
    ) = GameAnswer(
        id = "$itemId@$at",
        personId = "p",
        sessionId = "s",
        game = game,
        itemId = itemId,
        category = category,
        prompt = "prompt",
        real = "a",
        guess = "a",
        outcome = GameOutcome.MATCH,
        fact = fact,
        at = at,
    )

    @Test
    fun `a new category is appended at the end, facts most recent first`() {
        val interests = listOf(Interest("Food", "Sushi"))

        val result =
            GameProjection.project(
                interests,
                listOf(
                    answer("qq-1", "Cibo", "Pizza più di Sushi", at = 1),
                    answer("qq-2", "Cibo", "Mare più di Montagna", at = 2),
                ),
            )

        assertEquals(
            listOf(Interest("Food", "Sushi"), Interest("🎲 Cibo", "Mare più di Montagna · Pizza più di Sushi")),
            result,
        )
    }

    @Test
    fun `an existing game entry is replaced in place`() {
        val interests =
            listOf(
                Interest("A", "1"),
                Interest("🎲 Cibo", "old"),
                Interest("B", "2"),
            )

        val result = GameProjection.project(interests, listOf(answer("qq-1", "Cibo", "Pizza più di Sushi", at = 1)))

        assertEquals(
            listOf(Interest("A", "1"), Interest("🎲 Cibo", "Pizza più di Sushi"), Interest("B", "2")),
            result,
        )
    }

    @Test
    fun `entries not owned by the games and other game categories stay untouched and in order`() {
        val interests =
            listOf(
                Interest("Libri", "Gialli"),
                Interest("🎲 Viaggi", "Mare più di Montagna"),
                Interest("Musica", "Jazz"),
                Interest("🎲Cibo", "no space: typed by hand"),
            )

        val result = GameProjection.project(interests, listOf(answer("qq-1", "Cibo", "Pizza più di Sushi", at = 1)))

        assertEquals(interests + Interest("🎲 Cibo", "Pizza più di Sushi"), result)
    }

    @Test
    fun `at most twelve facts, the most recent ones`() {
        val answers = (1..15).map { answer("qq-$it", "Cibo", "f$it", at = it.toLong()) }

        val value = GameProjection.project(emptyList(), answers).single().value

        assertEquals((15 downTo 4).joinToString(" · ") { "f$it" }, value)
    }

    @Test
    fun `new games keep the full category with the latest fact from each card`() {
        val categories =
            mapOf(
                GameType.INDIZI to "Indizi · Rituali",
                GameType.ALBUM to "Album · Oggetti",
                GameType.PRIORITA to "Coppia · Cura",
            )

        for ((game, category) in categories) {
            val firstMatch = (1..14).map { answer("card-$it", category, "f$it", at = it.toLong(), game = game) }
            val revised = answer("card-1", category, "revised", at = 15, game = game)
            val value = GameProjection.project(emptyList(), firstMatch + revised).single().value
            val expected = (listOf("revised") + (14 downTo 2).map { "f$it" }).joinToString(" · ")

            assertEquals(expected, value, game.name)
        }
    }

    @Test
    fun `a card answered twice counts once, with its latest answer`() {
        val answers =
            listOf(
                answer("qq-1", "Cibo", "Pizza più di Sushi", at = 1),
                answer("qq-1", "Cibo", "Sushi più di Pizza", at = 5),
                // Same item id in another game is another card.
                answer("qq-1", "Cibo", "Altro gioco", at = 3, game = GameType.REGALI),
            )

        val value = GameProjection.project(emptyList(), answers).single().value

        assertEquals("Sushi più di Pizza · Altro gioco", value)
    }

    @Test
    fun `a card played again with a changed answer replaces its fact in the stored entry, the old one does not stay`() {
        val interests = listOf(Interest("🎲 Partner · Carattere", "Più: ti fa ridere · Meno: è puntuale"))
        val firstMatch =
            listOf(
                answer("pm-1", "Partner · Carattere", "Più: ti fa ridere", at = 1, game = GameType.PIU_MENO),
                answer("pm-2", "Partner · Carattere", "Meno: è puntuale", at = 2, game = GameType.PIU_MENO),
            )
        // The rematch deals pm-2 again and the person changed their mind.
        val rematch = listOf(answer("pm-2", "Partner · Carattere", "Più: è puntuale", at = 10, game = GameType.PIU_MENO))

        val result = GameProjection.project(interests, firstMatch + rematch)

        assertEquals(listOf(Interest("🎲 Partner · Carattere", "Più: è puntuale · Più: ti fa ridere")), result)
    }

    @Test
    fun `answers without a fact are ignored`() {
        val result =
            GameProjection.project(
                listOf(Interest("Libri", "Gialli")),
                listOf(
                    answer("q36-01", "36 domande", null, at = 1, game = GameType.TRENTASEI),
                    answer("pm-1", "Partner · Carattere", "Più: ti fa ridere", at = 2, game = GameType.PIU_MENO),
                    answer("pm-2", "Partner · Carattere", null, at = 3, game = GameType.PIU_MENO),
                ),
            )

        assertEquals(listOf(Interest("Libri", "Gialli"), Interest("🎲 Partner · Carattere", "Più: ti fa ridere")), result)
    }

    @Test
    fun `a card whose latest answer has no fact drops its old fact, and an empty category its entry`() {
        val interests = listOf(Interest("🎲 Partner · Carattere", "Più: ti fa ridere"), Interest("Libri", "Gialli"))

        val result =
            GameProjection.project(
                interests,
                listOf(
                    answer("pm-1", "Partner · Carattere", "Più: ti fa ridere", at = 1, game = GameType.PIU_MENO),
                    answer("pm-1", "Partner · Carattere", null, at = 2, game = GameType.PIU_MENO),
                ),
            )

        assertEquals(listOf(Interest("Libri", "Gialli")), result)
    }

    @Test
    fun `several new categories are appended the most recently played first`() {
        val result =
            GameProjection.project(
                emptyList(),
                listOf(
                    answer("qq-1", "Cibo", "a", at = 1),
                    answer("qq-2", "Viaggi", "b", at = 2),
                ),
            )

        assertEquals(listOf("🎲 Viaggi", "🎲 Cibo"), result.map { it.key })
    }
}
