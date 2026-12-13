package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameFact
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
     * Category, prompt and fact come from the [canonical] card of each card played: the Italian card
     * with the same id, so the history (and the interests and notes built from it) stays in Italian
     * whatever the language of play, and the same card played in two languages is one card. The
     * person's free text is saved as typed.
     *
     * @param cards the cards of the game, aligned with `state.items`.
     * @param canonical the Italian card of a card played; the card itself by default (an Italian game).
     */
    fun <C> build(
        rules: GameRules<C>,
        cards: List<C>,
        state: RitualState,
        personId: String,
        sessionId: String,
        gender: Gender?,
        startedAt: Long,
        canonical: (C) -> C = { it },
    ): List<GameAnswer> =
        state.answeredIndices.mapNotNull { i ->
            val card = cards.getOrNull(i) ?: return@mapNotNull null
            val item = state.items[i]
            val real = item.real ?: return@mapNotNull null
            val itemId = rules.itemId(card)
            val saved = canonical(card)
            GameAnswer(
                id = answerId(sessionId, itemId),
                personId = personId,
                sessionId = sessionId,
                game = rules.type,
                itemId = itemId,
                category = rules.category(saved),
                prompt = rules.prompt(saved, gender),
                real = real,
                guess = if (item.needsGuess) item.guess else null,
                outcome = if (item.needsGuess) item.outcome else null,
                fact = rules.fact(saved, real),
                at = startedAt + i,
            )
        }

    /**
     * The facts the answers of [state] say about the person, in play order, worded from [cards] as they
     * were played (the end screen shows them in the language of play; what is saved is the Italian
     * [GameAnswer.fact] of [build]). The same cards as [build], so one fact per saved fact.
     *
     * @param cards the cards of the game, aligned with `state.items`.
     */
    fun <C> facts(
        rules: GameRules<C>,
        cards: List<C>,
        state: RitualState,
    ): List<GameFact> =
        state.answeredIndices.mapNotNull { i ->
            val card = cards.getOrNull(i) ?: return@mapNotNull null
            val real = state.items[i].real ?: return@mapNotNull null
            rules.gameFact(card, real)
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
