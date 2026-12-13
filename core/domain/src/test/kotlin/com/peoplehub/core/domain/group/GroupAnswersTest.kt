package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Interest
import com.peoplehub.core.domain.util.GameProjection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GroupAnswersTest {
    private val pair = GroupCard.Pair("qq-001", "Cibo", "Pizza", "Sushi")
    private val other = GroupCard.Pair("qq-146", "Cibo", "Kebab dopo la festa", "Cornetto dopo la festa")
    private val gift = GroupCard.Gift("rg-001", "Biglietti per il concerto del tuo artista preferito")
    private val trait =
        GroupCard.Trait(
            id = "pm-121",
            deckCategory = "Carattere",
            prompt = "Risate fino alle lacrime per battute pessime",
            trait = "risate fino alle lacrime per battute pessime",
        )
    private val clue =
        GroupCard.Portrait(
            GameType.INDIZI,
            "in-067",
            "Indizi · Rituali",
            "Torni da una vacanza con gli amici. Qual è la prima cosa che fai?",
            "Rientro dopo una vacanza",
            listOf("Svuoto la valigia", "Mi butto sul letto", "Guardo le foto del viaggio"),
        )
    private val priority =
        GroupCard.Portrait(
            GameType.PRIORITA,
            "pr-001",
            "Coppia · Cura",
            "Domani hai un colloquio importante. Cosa ti aiuterebbe stasera?",
            "Prima di un impegno",
            listOf("Fare una prova insieme", "Uscire per distrarmi", "Preparare tutto per domani"),
        )
    private val answer = GroupAnswer(1, pair.id, "b", 123L, null, null)
    private val host = GroupPlayer("host", "Andrea", 0, 2, emptyList())
    private val guest = GroupPlayer("p01", "Lollo", 500, 1, listOf(answer))
    private val result = GroupResult(pair.game, 500L, listOf(host, guest))

    private fun mapped(
        card: GroupCard,
        real: String,
        guess: String? = null,
        outcome: GameOutcome? = null,
    ): GameAnswer {
        val vote = GroupAnswer(1, card.id, real, 123L, guess, outcome)
        val player = guest.copy(answers = listOf(vote))
        val final = GroupResult(card.game, 500L, listOf(player, host))
        GroupAnswers.validate(final, card.game, listOf(card.id), 1, listOf(card))
        return GroupAnswers.build("game", "person", card.game, player, listOf(card)).single()
    }

    @Test
    fun `a guest without a guess gets the canonical answer and a stable person-specific UUID`() {
        val saved = mapped(pair, "b")
        assertEquals(
            GameAnswer(
                id = "0639bfc3-e568-3544-acdf-eea7fddcb8aa",
                personId = "person",
                sessionId = "game",
                game = GameType.QUESTO_QUELLO,
                itemId = "qq-001",
                category = "Cibo",
                prompt = "Pizza o Sushi?",
                real = "b",
                guess = null,
                outcome = null,
                fact = "Sushi più di Pizza",
                at = 123L,
                mode = "group",
            ),
            saved,
        )
        assertEquals(saved, mapped(pair, "b"))
        assertNotEquals(saved.id, GroupAnswers.build("game", "other", pair.game, guest, listOf(pair)).single().id)
        assertNotEquals(saved.id, mapped(other, "b").id)
        assertEquals(listOf(Interest("🎲 Cibo", "Sushi più di Pizza")), GameProjection.project(emptyList(), listOf(saved)))
    }

    @Test
    fun `never writes host answers or missing votes`() {
        val andrea = host.copy(answers = listOf(answer))
        assertTrue(GroupAnswers.build("game", "person", pair.game, andrea, listOf(pair)).isEmpty())
        val silent = guest.copy(answers = emptyList())
        assertTrue(GroupAnswers.build("game", "person", pair.game, silent, listOf(pair)).isEmpty())
    }

    @Test
    fun `both match and miss are retained and portrait facts follow canonical option order`() {
        val hit = mapped(clue, "1", "1", GameOutcome.MATCH)
        assertEquals("Torni da una vacanza con gli amici. Qual è la prima cosa che fai?", hit.prompt)
        assertEquals("Rientro dopo una vacanza: Mi butto sul letto", hit.fact)
        assertEquals("1", hit.guess)
        assertEquals(GameOutcome.MATCH, hit.outcome)
        val miss = mapped(pair, "a", "b", GameOutcome.MISS)
        assertEquals("Pizza più di Sushi", miss.fact)
        assertEquals("b", miss.guess)
        assertEquals(GameOutcome.MISS, miss.outcome)
        val close = mapped(priority, "2,0", "2,1", GameOutcome.CLOSE)
        assertEquals("Prima di un impegno: Preparare tutto per domani → Fare una prova insieme", close.fact)
        assertEquals("2,1", close.guess)
        assertEquals(GameOutcome.CLOSE, close.outcome)
        assertEquals(GameOutcome.MISS, mapped(priority, "0,2", "2,0", GameOutcome.MISS).outcome)
    }

    @Test
    fun `gifts and traits keep indifferent votes without projecting a fact`() {
        assertEquals("Regali", mapped(gift, "yes").category)
        assertEquals("Sì: Biglietti per il concerto del tuo artista preferito", mapped(gift, "yes", "no", GameOutcome.MISS).fact)
        assertEquals("No: Biglietti per il concerto del tuo artista preferito", mapped(gift, "no", "maybe", GameOutcome.CLOSE).fact)
        assertNull(mapped(gift, "maybe", "maybe", GameOutcome.MATCH).fact)
        val plus = mapped(trait, "piu", "indiff", GameOutcome.CLOSE)
        assertEquals("Più o meno · Carattere", plus.category)
        assertEquals("Risate fino alle lacrime per battute pessime", plus.prompt)
        assertEquals("Più: risate fino alle lacrime per battute pessime", plus.fact)
        assertEquals("Meno: risate fino alle lacrime per battute pessime", mapped(trait, "meno", "piu", GameOutcome.MISS).fact)
        assertNull(mapped(trait, "indiff", "meno", GameOutcome.CLOSE).fact)
        assertEquals("Partner · Romanticismo", mapped(trait.copy(deckCategory = "Romanticismo"), "piu").category)
        assertEquals("Partner · Piccante", mapped(trait.copy(id = "pm-072", deckCategory = "Piccante", spicy = true), "piu").category)
    }

    @Test
    fun `rejects free text and non-canonical indices on either side of the prediction`() {
        val cases =
            mapOf(
                pair to listOf("Pizza", "B", ""),
                gift to listOf("si"),
                trait to listOf("più"),
                clue to listOf("5", "0,1", "01", "-1", "+0"),
                priority to listOf("0", "0,0", "2, 1", "1,5", "1,0,2"),
            )
        cases.forEach { (card, invalid) ->
            invalid.forEach { code ->
                assertThrows(IllegalArgumentException::class.java) { mapped(card, code) }
            }
        }
        assertThrows(IllegalArgumentException::class.java) { mapped(priority, "0,1", "0,0", GameOutcome.CLOSE) }
        assertThrows(IllegalArgumentException::class.java) { mapped(clue, "0", "bad", GameOutcome.MISS) }
    }

    @Test
    fun `a prediction and a coherent outcome must appear together`() {
        assertThrows(IllegalArgumentException::class.java) { mapped(pair, "a", "a") }
        assertThrows(IllegalArgumentException::class.java) { mapped(pair, "a", null, GameOutcome.MISS) }
        assertThrows(IllegalArgumentException::class.java) { mapped(pair, "a", "b", GameOutcome.CLOSE) }
        assertThrows(IllegalArgumentException::class.java) { mapped(trait, "piu", "meno", GameOutcome.CLOSE) }
        assertThrows(IllegalArgumentException::class.java) { mapped(priority, "0,1", "0,2", GameOutcome.MATCH) }
        assertThrows(IllegalArgumentException::class.java) { mapped(gift, "maybe", "yes", GameOutcome.MISS) }
    }

    private fun validate(
        final: GroupResult = result,
        ids: List<String> = listOf(pair.id, other.id),
        round: Int = 1,
    ) = GroupAnswers.validate(final, pair.game, ids, round, listOf(pair, other))

    @Test
    fun `manual early end can leave known unused cards but no future answers`() {
        validate()
        val second = answer.copy(round = 2, itemId = other.id)
        val withSecond = result.copy(players = listOf(host, guest.copy(answers = listOf(second))))
        validate(withSecond, round = 2)
        assertThrows(IllegalArgumentException::class.java) { validate(withSecond) }
        assertThrows(IllegalArgumentException::class.java) { validate(ids = listOf(other.id, pair.id)) }
        assertThrows(IllegalArgumentException::class.java) { validate(ids = listOf(pair.id, pair.id)) }
        assertEquals(emptySet<String>(), validate(ids = listOf(pair.id, "unknown"), round = 1))
        assertEquals(setOf("unknown"), validate(ids = listOf(pair.id, "unknown"), round = 2))
        assertThrows(IllegalArgumentException::class.java) { validate(result.copy(game = GameType.ALBUM)) }
        assertThrows(IllegalArgumentException::class.java) { validate(result.copy(endedAt = 122L)) }
        assertThrows(IllegalArgumentException::class.java) { validate(round = 0) }
    }

    @Test
    fun `skips absent cards and changed portrait cards while saving all recognized answers`() {
        val missingAnswer = GroupAnswer(2, "qq-999", "a", 200L, "a", GameOutcome.MATCH)
        val playerWithMissing = guest.copy(answers = listOf(answer, missingAnswer))
        val matchWithMissing = GroupResult(pair.game, 500L, listOf(host, playerWithMissing))

        val skippedMissing =
            GroupAnswers.validate(matchWithMissing, pair.game, listOf(pair.id, "qq-999"), 2, listOf(pair))
        assertEquals(setOf("qq-999"), skippedMissing)
        val builtPairs = GroupAnswers.build("game", "person", pair.game, playerWithMissing, listOf(pair), skippedMissing)
        assertEquals(listOf(pair.id), builtPairs.map { it.itemId })

        val badMissingOutcome = missingAnswer.copy(outcome = GameOutcome.MISS)
        assertThrows(IllegalArgumentException::class.java) {
            GroupAnswers.validate(
                GroupResult(pair.game, 500L, listOf(host, guest.copy(answers = listOf(answer, badMissingOutcome)))),
                pair.game,
                listOf(pair.id, "qq-999"),
                2,
                listOf(pair),
            )
        }

        val secondClue = clue.copy(id = "in-068")
        val driftedClue = GroupAnswer(1, clue.id, "3", 100L, "3", GameOutcome.MATCH)
        val okClue = GroupAnswer(2, secondClue.id, "1", 150L, null, null)
        val otherClueAnswers = listOf(GroupAnswer(1, clue.id, "0", 110L, null, null), okClue)
        val otherGuest = guest.copy(pid = "p02", points = 0, rank = 3, answers = otherClueAnswers)
        val clueMatch =
            GroupResult(GameType.INDIZI, 500L, listOf(host, guest.copy(answers = listOf(driftedClue, okClue)), otherGuest))

        val skippedClues =
            GroupAnswers.validate(clueMatch, GameType.INDIZI, listOf(clue.id, secondClue.id), 2, listOf(clue, secondClue))
        assertEquals(setOf(clue.id), skippedClues)
        val builtFirst = GroupAnswers.build("game", "p1", GameType.INDIZI, clueMatch.players[1], listOf(clue, secondClue), skippedClues)
        val builtOther = GroupAnswers.build("game", "p2", GameType.INDIZI, otherGuest, listOf(clue, secondClue), skippedClues)
        assertEquals(listOf(secondClue.id), builtFirst.map { it.itemId })
        assertEquals(listOf(secondClue.id), builtOther.map { it.itemId })

        val secondPriority = priority.copy(id = "pr-067")
        val driftedPriority = GroupAnswer(1, priority.id, "1,3", 100L, "1,0", GameOutcome.CLOSE)
        val okPriority = GroupAnswer(2, secondPriority.id, "2,0", 150L, null, null)
        val priorityPlayer = guest.copy(answers = listOf(driftedPriority, okPriority))
        val priorityMatch = GroupResult(GameType.PRIORITA, 500L, listOf(host, priorityPlayer))
        val skippedPriority =
            GroupAnswers.validate(
                priorityMatch,
                GameType.PRIORITA,
                listOf(priority.id, secondPriority.id),
                2,
                listOf(priority, secondPriority),
            )
        assertEquals(setOf(priority.id), skippedPriority)
        assertEquals(
            listOf(secondPriority.id),
            GroupAnswers.build("game", "p1", GameType.PRIORITA, priorityPlayer, listOf(priority, secondPriority), skippedPriority).map {
                it.itemId
            },
        )
    }

    @Test
    fun `validates all seats before saving anyone including host and unlinked guests`() {
        val prediction = answer.copy(guess = "a", outcome = GameOutcome.MISS)
        val protagonist = guest.copy(answers = listOf(prediction))
        val otherGuest = protagonist.copy(pid = "p02", rank = 3, points = 0)
        val invalid =
            listOf(
                listOf(guest),
                listOf(host, guest.copy(pid = "p20")),
                listOf(host, guest.copy(rank = 2)),
                listOf(host, guest.copy(name = "A\nB")),
                listOf(host, guest.copy(answers = listOf(answer, answer))),
                listOf(host, protagonist, otherGuest),
                listOf(host, guest, otherGuest.copy(pid = guest.pid)),
                listOf(host.copy(answers = listOf(prediction)), guest),
            )
        invalid.forEach { players ->
            assertThrows(IllegalArgumentException::class.java) { validate(result.copy(players = players)) }
        }
        validate(result.copy(players = listOf(host, guest, otherGuest)))
    }
}
