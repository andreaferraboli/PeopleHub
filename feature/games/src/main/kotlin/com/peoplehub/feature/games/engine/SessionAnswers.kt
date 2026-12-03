package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Gender
import java.util.UUID
import kotlin.math.roundToInt

/** Turns a game into the [GameAnswer]s to save, and the answer history into a score. Pure. */
object SessionAnswers {
    /**
     * The answers of every card the person answered in [state], in play order, including the ones
     * Andrea did not guess yet (a game left half way): those keep `guess` and `outcome` null, while
     * the fact is computed from the person's answer anyway. Each one is stamped `startedAt + index` so
     * the history keeps the play order inside a session (the interests projection sorts by `at`, most
     * recent first), and gets the stable id [answerId], so saving the same game again rewrites the
     * same documents instead of adding new ones.
     *
     * @param cards the cards of the game, aligned with `state.items`.
     */
    fun <C> build(
        rules: GameRules<C>,
        cards: List<C>,
        state: RitualState,
        personId: String,
        sessionId: String,
        gender: Gender?,
        startedAt: Long,
    ): List<GameAnswer> =
        state.answeredIndices.mapNotNull { i ->
            val card = cards.getOrNull(i) ?: return@mapNotNull null
            val item = state.items[i]
            val real = item.real ?: return@mapNotNull null
            val itemId = rules.itemId(card)
            GameAnswer(
                id = answerId(sessionId, itemId),
                personId = personId,
                sessionId = sessionId,
                game = rules.type,
                itemId = itemId,
                category = rules.category(card),
                prompt = rules.prompt(card, gender),
                real = real,
                guess = if (item.needsGuess) item.guess else null,
                outcome = if (item.needsGuess) item.outcome else null,
                fact = rules.fact(card, real),
                at = startedAt + i,
            )
        }

    /** The document id of the answer to card [itemId] in match [sessionId]: the same on every save. */
    fun answerId(
        sessionId: String,
        itemId: String,
    ): String = UUID.nameUUIDFromBytes("$sessionId/$itemId".toByteArray(Charsets.UTF_8)).toString()

    /**
     * "Vi conoscete al N%": the average points (MATCH 1, CLOSE 0.5, MISS 0) of the latest answer
     * per (game, card) that has an outcome, as a whole percentage; `null` when nothing was scored.
     */
    fun knowPercent(answers: List<GameAnswer>): Int? {
        val latest =
            answers
                .filter { it.outcome != null }
                .groupBy { it.game to it.itemId }
                .values
                .map { group -> group.maxBy { it.at } }
        if (latest.isEmpty()) return null
        val points = latest.sumOf { pointsOf(it.outcome ?: GameOutcome.MISS) }
        return (points * PERCENT / latest.size).roundToInt()
    }

    /** The score of a finished game as a whole percentage of its judged cards (0 when none). */
    fun percentOf(state: RitualState): Int =
        if (state.scoredCount == 0) 0 else (state.score * PERCENT / state.scoredCount).roundToInt()

    private const val PERCENT = 100.0
}
