package com.peoplehub.core.data.group

import com.google.firebase.Timestamp
import com.peoplehub.core.domain.group.GroupAnswer
import com.peoplehub.core.domain.group.GroupPlayer
import com.peoplehub.core.domain.group.GroupResult
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType

/**
 * Reject a malformed final document as a whole. Nothing here becomes a fact: the domain checks
 * round/card alignment and codes and rebuilds all persisted text from the Italian deck.
 */
internal object GroupResultMapper {
    fun read(
        data: Map<String, Any>,
        game: GameType,
        roster: Map<String, String>,
        createdAt: Timestamp,
        endedAt: Timestamp,
    ): GroupResult {
        require(data.keys == setOf("game", "endedAt", "players", "awards", "categories"))
        require(data["game"] == game.key && data["endedAt"] == endedAt && endedAt >= createdAt)
        val players = data["players"] as Map<*, *>
        require(players.keys == roster.keys)
        val awards = data["awards"] as Map<*, *>
        require(awards.keys == setOf("contrarian", "predictable", "mysterious", "fastest"))
        require(awards.values.all { it == null || it in players })
        (data["categories"] as List<*>).forEach { validateCategory(it as Map<*, *>) }

        return GroupResult(
            game = game,
            endedAt = endedAt.millis(),
            players =
                roster
                    .map { (pid, name) ->
                        val player = players[pid] as Map<*, *>
                        require(player.keys == setOf("name", "points", "rank", "knownBy", "knows", "twin", "answers"))
                        require(player["name"] == name)
                        for (field in listOf("knownBy", "knows", "twin")) {
                            val other = player[field]
                            require(other == null || (other in players && other != pid))
                        }
                        GroupPlayer(
                            pid = pid,
                            name = name,
                            points = player.int("points"),
                            rank = player.int("rank"),
                            answers =
                                (player["answers"] as List<*>).map {
                                    answer(it as Map<*, *>, createdAt, endedAt)
                                },
                        )
                    }.sortedBy { it.rank },
        )
    }

    private fun answer(data: Map<*, *>, createdAt: Timestamp, endedAt: Timestamp): GroupAnswer {
        require(data.keys == setOf("round", "itemId", "real", "at", "guess", "outcome"))
        val at = data["at"] as Timestamp
        require(at in createdAt..endedAt)
        return GroupAnswer(
            round = data.int("round"),
            itemId = data["itemId"] as String,
            real = data["real"] as String,
            at = at.millis(),
            guess = data["guess"] as String?,
            outcome = (data["outcome"] as String?)?.let { requireNotNull(GameOutcome.fromKey(it)) },
        )
    }

    private fun validateCategory(data: Map<*, *>) {
        require(data.keys == setOf("category", "answers", "guesses", "matches", "close", "misses"))
        require((data["category"] as String).isNotBlank())
        require(data.int("answers") >= 0)
        val guesses = data.int("guesses")
        val outcomes = listOf("matches", "close", "misses").map { data.int(it) }
        require(outcomes.all { it >= 0 } && outcomes.sumOf { it.toLong() } == guesses.toLong())
    }

    private fun Map<*, *>.int(key: String) = Math.toIntExact(this[key] as Long)

    private fun Timestamp.millis() = seconds * 1_000L + nanoseconds / 1_000_000
}
