package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.util.GameScoring
import java.util.UUID

/** Checks a confirmed result before any import and derives permanent answers solely from canonical cards. */
object GroupAnswers {
    /** Validate all seats together, including answers that will never be persisted. */
    fun validate(
        result: GroupResult,
        game: GameType,
        itemIds: List<String>,
        round: Int,
        cards: List<GroupCard>,
    ) {
        require(result.game == game)
        require(itemIds.size in 1..30 && round in 1..itemIds.size)
        require(itemIds.distinct().size == itemIds.size)
        val byId = cards.associateBy { it.id }
        require(itemIds.all { byId[it]?.game == game })
        validateStandings(result.players, round)

        val guessedRounds = mutableSetOf<Int>()
        for (player in result.players) {
            var previous = 0
            for (answer in player.answers) {
                require(answer.round > previous && answer.round <= round)
                previous = answer.round
                require(itemIds[answer.round - 1] == answer.itemId)
                require(answer.at in 0..result.endedAt)
                if (answer.guess != null) {
                    require(player.pid != "host" && guessedRounds.add(answer.round))
                }
                verifiedFact(byId.getValue(answer.itemId), answer)
            }
        }
    }

    private fun validateStandings(
        players: List<GroupPlayer>,
        round: Int,
    ) {
        require(players.size in 2..20)
        require(players.distinctBy { it.pid }.size == players.size)
        require(players.singleOrNull { it.pid == "host" }?.name == "Andrea")
        val ordered = players.sortedWith(compareByDescending<GroupPlayer> { it.points }.thenBy { it.pid })
        ordered.forEachIndexed { index, player ->
            require(player.pid == "host" || player.pid.matches(guestPid))
            require(player.points in 0..round * 2_000 && player.rank == index + 1)
            val name = player.name
            require(name.isNotEmpty() && name == name.trim() && name.codePointCount(0, name.length) <= 32)
            require(name.none { it == '\n' || it == '\r' })
        }
    }

    /** Map one guest of a validated result. A retry rewrites the same IDs for this person and match. */
    fun build(
        gameId: String,
        personId: String,
        game: GameType,
        player: GroupPlayer,
        cards: List<GroupCard>,
    ): List<GameAnswer> {
        if (player.pid == "host") return emptyList()
        require(player.pid.matches(guestPid) && personId.isNotBlank())
        val byId = cards.associateBy { it.id }
        return player.answers.map { answer ->
            val card = requireNotNull(byId[answer.itemId])
            require(card.game == game)
            val key = "$gameId/$personId/${card.id}"
            GameAnswer(
                id = UUID.nameUUIDFromBytes(key.toByteArray(Charsets.UTF_8)).toString(),
                personId = personId,
                sessionId = gameId,
                game = game,
                itemId = card.id,
                category = card.category,
                prompt = card.prompt,
                real = answer.real,
                guess = answer.guess,
                outcome = answer.outcome,
                fact = verifiedFact(card, answer),
                at = answer.at,
                mode = "group",
            )
        }
    }

    private fun verifiedFact(
        card: GroupCard,
        answer: GroupAnswer,
    ): String? {
        val canonical = fact(card, answer.real)
        val expected =
            answer.guess?.let { guess ->
                fact(card, guess) // Guesses must use the same strict codes as answers.
                GameScoring.scoreGroup(card.game, answer.real, guess)
            }
        require(answer.outcome == expected)
        return canonical
    }

    /** Null denotes a valid indifferent vote. Any other unsupported code invalidates the result. */
    private fun fact(
        card: GroupCard,
        code: String,
    ): String? =
        when (card) {
            is GroupCard.Pair ->
                requireNotNull(GameScoring.factQuestoQuello(card.a, card.b, code)) { "Invalid pair choice" }.saved
            is GroupCard.Gift -> {
                require(GameScoring.isValidGroupCode(card.game, code)) { "Invalid gift vote" }
                GameScoring.factRegali(card.prompt, code)?.saved
            }
            is GroupCard.Trait -> {
                require(GameScoring.isValidGroupCode(card.game, code)) { "Invalid trait vote" }
                GameScoring.factPiuMeno(card.trait, code)?.saved
            }
            is GroupCard.Portrait ->
                requireNotNull(GameScoring.factPortrait(card.game, card.subject, card.options, code)) {
                    "Invalid portrait choice"
                }.saved
        }
}
