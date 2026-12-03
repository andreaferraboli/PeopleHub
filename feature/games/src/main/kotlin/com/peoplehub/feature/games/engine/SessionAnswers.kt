package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Gender
import kotlin.math.roundToInt

/** Turns a game into the [GameAnswer]s to save, and the answer history into a score. Pure. */
object SessionAnswers {
    /**
     * The answers of every completed card of [state], in play order. Each one is stamped
     * `startedAt + index` so the history keeps the play order inside a session (the interests
     * projection sorts by `at`, most recent first).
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
        state.completedIndices.mapNotNull { i ->
            val card = cards.getOrNull(i) ?: return@mapNotNull null
            val item = state.items[i]
            val real = item.real ?: return@mapNotNull null
            GameAnswer(
                personId = personId,
                sessionId = sessionId,
                game = rules.type,
                itemId = rules.itemId(card),
                category = rules.category(card),
                prompt = rules.prompt(card, gender),
                real = real,
                guess = if (item.needsGuess) item.guess else null,
                outcome = if (item.needsGuess) item.outcome else null,
                fact = rules.fact(card, real),
                at = startedAt + i,
            )
        }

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
