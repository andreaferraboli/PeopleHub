package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Gender

/**
 * One card of the end-of-game recap, already readable: the card as it was shown and both answers
 * as labels (the choice, "Più", "Sì", the free text), never as answer codes.
 *
 * @property prompt the card's text, shortened for a list.
 * @property real what the person answered.
 * @property guess what Andrea guessed; `null` when his time ran out.
 */
data class RecapCard(
    val prompt: String,
    val real: String,
    val guess: String?,
)

/**
 * The cards of a finished game grouped by outcome, in play order.
 *
 * @property skipped how many cards the person skipped (or let run out): they are in no group.
 */
data class GameRecap(
    val matched: List<RecapCard> = emptyList(),
    val close: List<RecapCard> = emptyList(),
    val missed: List<RecapCard> = emptyList(),
    val skipped: Int = 0,
) {
    /** The group of [outcome]. */
    fun cardsOf(outcome: GameOutcome): List<RecapCard> =
        when (outcome) {
            GameOutcome.MATCH -> matched
            GameOutcome.CLOSE -> close
            GameOutcome.MISS -> missed
        }

    /** Whether no card has an outcome (only activities, skipped cards, or a game left before any guess). */
    val isEmpty: Boolean
        get() = matched.isEmpty() && close.isEmpty() && missed.isEmpty()
}

/** Builds the [GameRecap] of a game. Pure. */
object Recap {
    /**
     * Groups the judged cards of [state] by outcome. Left out: the cards the person skipped (only
     * counted), the activities (no guess, no outcome) and the cards still waiting for a guess or a
     * verdict when the game ended. A guess Andrea did not give (time out) is a miss with no guess.
     *
     * @param cards the cards of the game, aligned with `state.items`.
     */
    fun <C> build(
        rules: GameRules<C>,
        cards: List<C>,
        state: RitualState,
        gender: Gender?,
    ): GameRecap {
        val groups = mutableMapOf<GameOutcome, MutableList<RecapCard>>()
        state.items.forEachIndexed { i, item ->
            val card = cards.getOrNull(i) ?: return@forEachIndexed
            val real = item.real
            val outcome = item.outcome
            if (item.skipped || !item.needsGuess || real == null || outcome == null) return@forEachIndexed
            groups.getOrPut(outcome) { mutableListOf() } +=
                RecapCard(
                    prompt = rules.shortPrompt(card, gender),
                    real = rules.answerLabel(card, real),
                    guess = item.guess?.let { rules.answerLabel(card, it) },
                )
        }
        return GameRecap(
            matched = groups[GameOutcome.MATCH].orEmpty(),
            close = groups[GameOutcome.CLOSE].orEmpty(),
            missed = groups[GameOutcome.MISS].orEmpty(),
            skipped = state.items.count { it.skipped },
        )
    }
}

/**
 * The cup at the end of a game, from the score: gold, silver, bronze, or the consolation cup (a
 * gentler, ironic landing) for a low score.
 */
enum class TrophyTier {
    GOLD,
    SILVER,
    BRONZE,
    CONSOLATION,
    ;

    companion object {
        /** Lowest percentage of each tier. */
        const val GOLD_FROM: Int = 80
        const val SILVER_FROM: Int = 60
        const val BRONZE_FROM: Int = 35

        /**
         * The tier of a game scored [percent] over [scoredCount] judged cards. A game with nothing
         * judged (only activities, or left before any guess) gets the bronze cup, not the consolation
         * one: there is nothing to tease about.
         */
        fun of(
            percent: Int,
            scoredCount: Int,
        ): TrophyTier =
            when {
                scoredCount == 0 -> BRONZE
                percent >= GOLD_FROM -> GOLD
                percent >= SILVER_FROM -> SILVER
                percent >= BRONZE_FROM -> BRONZE
                else -> CONSOLATION
            }
    }
}
