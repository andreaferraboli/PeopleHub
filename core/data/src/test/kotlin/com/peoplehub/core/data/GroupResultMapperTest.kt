package com.peoplehub.core.data

import com.google.firebase.Timestamp
import com.peoplehub.core.data.group.GroupResultMapper
import com.peoplehub.core.domain.model.GameType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class GroupResultMapperTest {
    private val createdAt = Timestamp(1L, 0)
    private val endedAt = Timestamp(3L, 0)
    private val roster = mapOf("host" to "Andrea", "p01" to "Ada")
    private val answer =
        mapOf(
            "round" to 1L,
            "itemId" to "qq-001",
            "real" to "a",
            "at" to Timestamp(2L, 123_999_000),
            "guess" to null,
            "outcome" to null,
        )

    @Test
    fun `answers use truncated server milliseconds and preserve an absent guess`() {
        val result = read(answer)
        val saved =
            result.players
                .single { it.pid == "p01" }
                .answers
                .single()
        assertEquals(2_123L, saved.at)
        assertNull(saved.guess)
        assertNull(saved.outcome)
    }

    @Test
    fun `a missing outcome key or an unknown outcome is not a timeout`() {
        assertThrows(IllegalArgumentException::class.java) { read(answer - "outcome") }
        assertThrows(IllegalArgumentException::class.java) { read(answer + ("outcome" to "unknown")) }
    }

    @Test
    fun `an answer outside the session or from a renamed seat invalidates the import`() {
        assertThrows(IllegalArgumentException::class.java) { read(answer + ("at" to Timestamp(4L, 0))) }
        assertThrows(IllegalArgumentException::class.java) { read(answer, name = "Alice") }
    }

    private fun read(input: Map<String, Any?>, name: String = "Ada") =
        GroupResultMapper.read(
            data =
                mapOf(
                    "game" to "questo_quello",
                    "endedAt" to endedAt,
                    "players" to
                        mapOf(
                            "host" to player("Andrea", 1L, emptyList()),
                            "p01" to player(name, 2L, listOf(input)),
                        ),
                    "awards" to mapOf("contrarian" to null, "predictable" to null, "mysterious" to null, "fastest" to null),
                    "categories" to
                        listOf(
                            mapOf("category" to "Cibo", "answers" to 1L, "guesses" to 0L, "matches" to 0L, "close" to 0L, "misses" to 0L),
                        ),
                ),
            game = GameType.QUESTO_QUELLO,
            roster = roster,
            createdAt = createdAt,
            endedAt = endedAt,
        )

    private fun player(name: String, rank: Long, answers: List<Map<String, Any?>>) =
        mapOf(
            "name" to name,
            "points" to 0L,
            "rank" to rank,
            "knownBy" to null,
            "knows" to null,
            "twin" to null,
            "answers" to answers,
        )
}
