package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import kotlin.random.Random

/**
 * Pure rules for playing the same game again with the same person: which cards are already
 * registered and which ones a new match deals.
 *
 * A card is **registered** for a person when their game history holds an answer to it, i.e. the same
 * (`game`, `itemId`) with a non-null `real`. Skipped cards are never saved (see the games'
 * `SessionAnswers`), so they stay new and come back in the next match. For the 36 questions this
 * means a question counts as done once its answer was saved, and an activity once "Done" was tapped,
 * even with an empty note (its answer is the note, possibly empty); a skipped activity stays new.
 *
 * A new match deals only new cards. With "replay" on, the registered ones come back too, after the
 * new ones: that is how the person changes an answer, and the latest answer then wins everywhere
 * ([GameProjection], [TrentaseiNotes]).
 */
object GameHistory {
    /**
     * The item ids of [game] already registered for the person: everything in [history] (as last read
     * from the repository) plus [pending], the answers this screen saved or is saving and whose
     * snapshot may not have arrived yet.
     */
    fun playedItemIds(
        game: GameType,
        history: List<GameAnswer>,
        pending: List<GameAnswer> = emptyList(),
    ): Set<String> =
        (history.asSequence() + pending.asSequence())
            .filter { it.game == game && it.real != null }
            .mapTo(mutableSetOf()) { it.itemId }

    /**
     * The cards a match may use, in [eligible] order: the new ones only, or every eligible card when
     * [replay] is on (new ones first).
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
     * The cards of a shuffled match of at most [rounds] cards: the new ones shuffled, then, only when
     * [replay] is on, the registered ones shuffled. Without replay a match with fewer new cards than
     * [rounds] is simply shorter; it is never filled with registered cards.
     */
    fun <C> deal(
        eligible: List<C>,
        played: Set<String>,
        replay: Boolean,
        rounds: Int,
        random: Random,
        idOf: (C) -> String,
    ): List<C> {
        val (old, new) = eligible.partition { idOf(it) in played }
        val shuffled = new.shuffled(random) + if (replay) old.shuffled(random) else emptyList()
        return shuffled.take(rounds)
    }
}
