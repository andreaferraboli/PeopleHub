package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.util.GameScoring
import java.util.UUID

/** Checks a confirmed result before any import and derives permanent answers solely from canonical cards. */
object GroupAnswers {
    /**
     * Validate all seats together, including answers that will never be persisted.
     *
     * Cards missing from the local deck or changed in option count (deck drift between web and APK)
     * are skipped rather than rejecting the whole match. Returns the IDs of skipped played cards so
     * they can be reported in the recap and excluded from every guest's import.
     */
    fun validate(
        result: GroupResult,
        game: GameType,
        itemIds: List<String>,
        round: Int,
        cards: List<GroupCard>,
    ): Set<String> {
        require(result.game == game && game in GroupSetup.games)
        require(itemIds.size in 1..GroupSetup.ROUND_LIMIT && round in 1..itemIds.size)
        require(itemIds.distinct().size == itemIds.size)
        require(cards.all { it.game == game })
        val byId = cards.associateBy { it.id }
        validateStandings(result.players, round)

        val skipped = linkedSetOf<String>()
        itemIds.take(round).filterTo(skipped) { it !in byId }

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
                verifyProtocol(game, answer)
                val card = byId[answer.itemId]
                if (card == null || !fitsLocalCard(card, answer)) {
                    skipped += answer.itemId
                }
            }
        }
        return skipped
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

    /**
     * Map one guest of a validated result, skipping unrecognized or drifted cards in [skippedCardIds].
     * A retry rewrites the same IDs for this person and match.
     */
    fun build(
        gameId: String,
        personId: String,
        game: GameType,
        player: GroupPlayer,
        cards: List<GroupCard>,
        skippedCardIds: Set<String> = emptySet(),
    ): List<GameAnswer> {
        if (player.pid == "host") return emptyList()
        require(player.pid.matches(guestPid) && personId.isNotBlank())
        val byId = cards.associateBy { it.id }
        return player.answers.mapNotNull { answer ->
            if (answer.itemId in skippedCardIds) return@mapNotNull null
            val card = byId[answer.itemId] ?: return@mapNotNull null
            require(card.game == game)
            verifyProtocol(game, answer)
            if (!fitsLocalCard(card, answer)) return@mapNotNull null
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
                fact = fact(card, answer.real),
                at = answer.at,
                mode = "group",
            )
        }
    }

    private fun verifyProtocol(
        game: GameType,
        answer: GroupAnswer,
    ) {
        require(GameScoring.isValidGroupCode(game, answer.real)) { "Invalid answer code" }
        val expected =
            answer.guess?.let { guess ->
                require(GameScoring.isValidGroupCode(game, guess)) { "Invalid guess code" }
                GameScoring.score(game, answer.real, guess)
            }
        require(answer.outcome == expected)
    }

    private fun fitsLocalCard(
        card: GroupCard,
        answer: GroupAnswer,
    ): Boolean =
        when (card) {
            is GroupCard.Portrait ->
                GameScoring.portraitIndices(card.game, answer.real, card.options.size) != null &&
                    (answer.guess == null || GameScoring.portraitIndices(card.game, answer.guess, card.options.size) != null)
            is GroupCard.Pair,
            is GroupCard.Gift,
            is GroupCard.Trait,
            -> true
        }

    /** Null denotes a valid indifferent vote. Callers must validate protocol codes first. */
    private fun fact(
        card: GroupCard,
        code: String,
    ): String? =
        when (card) {
            is GroupCard.Pair ->
                requireNotNull(GameScoring.factQuestoQuello(card.a, card.b, code)) { "Invalid pair choice" }.saved
            is GroupCard.Gift -> GameScoring.factRegali(card.prompt, code)?.saved
            is GroupCard.Trait -> GameScoring.factPiuMeno(card.trait, code)?.saved
            is GroupCard.Portrait ->
                requireNotNull(GameScoring.factPortrait(card.game, card.subject, card.options, code)) {
                    "Invalid portrait choice"
                }.saved
        }
}
