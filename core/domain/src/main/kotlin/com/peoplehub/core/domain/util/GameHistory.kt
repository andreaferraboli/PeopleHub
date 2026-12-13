package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import kotlin.random.Random

/**
 * Pure rules for playing the same game again with the same person: which cards are already
 * registered and which ones a new match deals.
 *
 * In a group game the person's own answer registers a card, even when Andrea had no guess.
 * In a one-phone game a card is **registered** for a person when their history holds a complete
 * answer for the same (`game`, `itemId`) with a non-null `real` and, for cards Andrea guesses, a non-null
 * `outcome`. A match left half way saves the person's answers without a guess or a verdict (to keep
 * them in the history and in the interests), but those cards were not really played, so they stay new;
 * in the games played in turns by block (Questo o quello, Swipe regali) that is every card the person
 * answered before leaving. Skipped cards are never saved (see the games' `SessionAnswers`), so they stay
 * new too. For the 36 questions a question counts as done once its answer was judged, and an activity
 * (no guess) once "Done" was tapped, even with an empty note (its answer is the note, possibly empty).
 *
 * A new match deals only new cards. With "replay" on, the registered ones come back too: that is how
 * the person changes an answer, and the latest answer then wins everywhere ([GameProjection],
 * [TrentaseiNotes]).
 */
object GameHistory {
    /**
     * The item ids of [game] already registered for the person: everything in [history] (as last read
     * from the repository) plus [pending], the answers this screen saved or is saving and whose
     * snapshot may not have arrived yet.
     *
     * @param needsGuess whether the card [itemId] is guessed by Andrea (the game's rules); an answer to
     * such a card in a one-phone game counts only with an `outcome`.
     */
    fun playedItemIds(
        game: GameType,
        history: List<GameAnswer>,
        pending: List<GameAnswer> = emptyList(),
        needsGuess: (itemId: String) -> Boolean,
    ): Set<String> =
        (history.asSequence() + pending.asSequence())
            .filter { it.game == game && it.real != null }
            .filter { it.mode == "group" || it.outcome != null || !needsGuess(it.itemId) }
            .mapTo(mutableSetOf()) { it.itemId }

    /**
     * The cards a match may use, in [eligible] order: the new ones only, or every eligible card when
     * [replay] is on (new ones first, then the registered ones).
     */
    fun <C> pool(
        eligible: List<C>,
        played: Set<String>,
        replay: Boolean,
        idOf: (C) -> String,
    ): List<C> {
        val (old, new) = eligible.partition { idOf(it) in played }
        return if (replay) new + old else new
    }

    /**
     * The cards of a shuffled match of at most [rounds] cards: the [pool] of a shuffled [eligible], so
     * the new ones shuffled, then, only when [replay] is on, the registered ones shuffled. Without replay
     * a match with fewer new cards than [rounds] is simply shorter; it is never filled with registered
     * cards.
     */
    fun <C> deal(
        eligible: List<C>,
        played: Set<String>,
        replay: Boolean,
        rounds: Int,
        random: Random,
        idOf: (C) -> String,
    ): List<C> = pool(eligible.shuffled(random), played, replay, idOf).take(rounds)
}
