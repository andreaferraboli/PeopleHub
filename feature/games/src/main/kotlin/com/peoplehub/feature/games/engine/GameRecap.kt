package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome

/**
 * The fixed answers of the games, which the UI shows in the user's language. [SPOKEN] is the 36
 * questions' "said out loud" ([TrentaseiRules.SPOKEN]).
 */
enum class AnswerWord { MORE, NEUTRAL, LESS, YES, NO, MAYBE, SPOKEN }

/** A card as the recap shows it: its text, or the two sides of a choice joined by the UI. */
sealed interface RecapPrompt {
    /** The card's text as it was played, shortened for a list. */
    data class Text(
        val text: String,
    ) : RecapPrompt

    /** Questo o quello: the two sides as they were played, shown as "[a] or [b]?" in the user's language. */
    data class Choice(
        val a: String,
        val b: String,
    ) : RecapPrompt
}

/** An answer as the recap shows it: a fixed [AnswerWord], or text shown as it is. */
sealed interface RecapAnswer {
    /** A fixed answer ("Più", "Sì"...), translated by the UI. */
    data class Word(
        val word: AnswerWord,
    ) : RecapAnswer

    /** Text from the deck (the chosen side of Questo o quello) or the person's free text. */
    data class Text(
        val text: String,
    ) : RecapAnswer
}

/**
 * One card of the end-of-game recap: the card as it was shown and both answers as [RecapAnswer]s,
 * never as answer codes.
 *
 * @property prompt the card as it was played ([GameRules.recapPrompt]).
 * @property real what the person answered.
 * @property guess what Andrea guessed; `null` when his time ran out.
 */
data class RecapCard(
    val prompt: RecapPrompt,
    val real: RecapAnswer,
    val guess: RecapAnswer?,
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
     * Groups by outcome the judged ones among [answers], the game's answers as they are saved
     * ([SessionAnswers.build], in play order). Left out: the activities (no guess, no outcome) and the
     * cards still waiting for a guess or a verdict when the game ended. A guess Andrea did not give
     * (time out) is a miss with no guess. The cards the person skipped are not among the answers:
     * they are only counted, as [skipped].
     *
     * @param cards the cards of the game, matched to the answers by [GameRules.itemId] to read the
     *   labels of the answers.
     */
    fun <C> build(
        rules: GameRules<C>,
        cards: List<C>,
        answers: List<GameAnswer>,
        skipped: Int,
    ): GameRecap {
        val byId = cards.associateBy(rules::itemId)
        val groups =
            answers
                .mapNotNull { answer ->
                    val outcome = answer.outcome ?: return@mapNotNull null
                    val real = answer.real ?: return@mapNotNull null
                    val card = byId[answer.itemId] ?: return@mapNotNull null
                    outcome to
                        RecapCard(
                            prompt = rules.recapPrompt(card, answer.prompt),
                            real = rules.answerLabel(card, real),
                            guess = answer.guess?.let { rules.answerLabel(card, it) },
                        )
                }.groupBy(keySelector = { it.first }, valueTransform = { it.second })
        return GameRecap(
            matched = groups[GameOutcome.MATCH].orEmpty(),
            close = groups[GameOutcome.CLOSE].orEmpty(),
            missed = groups[GameOutcome.MISS].orEmpty(),
            skipped = skipped,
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
