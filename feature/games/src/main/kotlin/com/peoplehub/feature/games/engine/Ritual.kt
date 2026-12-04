package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome

/** Who holds the phone. */
enum class Player { PERSON, ANDREA }

/**
 * How the turns alternate.
 * - [PER_CARD]: for every card the person answers, Andrea guesses, then the reveal (36 domande).
 * - [BLOCK]: the person answers every card, then Andrea guesses every card, then all the reveals in
 *   sequence (Più/Meno, Questo o quello, Swipe regali).
 */
enum class TurnOrder { PER_CARD, BLOCK }

/** The phase of the shared game rite. Indices point into [RitualState.items]. */
sealed interface RitualPhase {
    /** The deck is being shuffled (fan + countdown). */
    data object Shuffle : RitualPhase

    /** The phone is covered and must be passed to [to] and unlocked. */
    data class HandOff(
        val to: Player,
        val index: Int,
    ) : RitualPhase

    /** [player] is answering card [index]. */
    data class Answer(
        val player: Player,
        val index: Int,
    ) : RitualPhase

    /** Card [index] is revealed with both answers. */
    data class Reveal(
        val index: Int,
    ) : RitualPhase

    /** Every card is done (or the game was ended early). */
    data object Finished : RitualPhase
}

/**
 * One card of the game.
 *
 * @property needsGuess `false` for the 36 questions' activities: the person's turn only, no guess,
 * no reveal, no outcome.
 * @property real the person's answer (an answer code or free text).
 * @property guess Andrea's guess, `null` until given (or when he ran out of time).
 * @property outcome the verdict; for free-text answers it stays `null` until the person judges it.
 * @property skipped the person skipped the card (or ran out of time): it is left out of Andrea's
 * turn, of the reveals and of what gets saved.
 */
data class RitualItem(
    val needsGuess: Boolean = true,
    val real: String? = null,
    val guess: String? = null,
    val outcome: GameOutcome? = null,
    val skipped: Boolean = false,
) {
    /** Whether this card has a complete result (answer and, when guessed, a verdict). */
    val isComplete: Boolean
        get() = !skipped && real != null && (!needsGuess || outcome != null)

    /**
     * Whether the person answered this card, so it is worth saving even without Andrea's guess or a
     * verdict yet (a game left half way).
     */
    val isAnswered: Boolean
        get() = !skipped && real != null

    /** Points of the outcome: MATCH 1, CLOSE 0.5, MISS 0. */
    val points: Double
        get() = outcome?.let(::pointsOf) ?: 0.0
}

/** The whole state of a game in progress. Immutable: every move returns a new state. */
data class RitualState(
    val order: TurnOrder,
    val items: List<RitualItem>,
    val phase: RitualPhase = RitualPhase.Shuffle,
) {
    /** The card the current phase is about, or `null` during the shuffle and at the end. */
    val currentIndex: Int?
        get() =
            when (val p = phase) {
                is RitualPhase.HandOff -> p.index
                is RitualPhase.Answer -> p.index
                is RitualPhase.Reveal -> p.index
                RitualPhase.Shuffle, RitualPhase.Finished -> null
            }

    /** Indices of the cards with a complete result. */
    val completedIndices: List<Int>
        get() = items.indices.filter { items[it].isComplete }

    /** Indices of the cards the person answered: what gets saved, complete or not. */
    val answeredIndices: List<Int>
        get() = items.indices.filter { items[it].isAnswered }

    /** Sum of the points of every judged card. */
    val score: Double
        get() = items.sumOf { if (it.skipped) 0.0 else it.points }

    /** How many cards have an outcome (the maximum [score]). */
    val scoredCount: Int
        get() = items.count { !it.skipped && it.outcome != null }
}

/** Points of an outcome: MATCH 1, CLOSE 0.5, MISS 0. */
fun pointsOf(outcome: GameOutcome): Double =
    when (outcome) {
        GameOutcome.MATCH -> 1.0
        GameOutcome.CLOSE -> 0.5
        GameOutcome.MISS -> 0.0
    }

/**
 * Computes the outcome of card [index] from the person's [real] answer and Andrea's [guess]; `null`
 * means "the person judges it at the reveal" (free-text answers).
 */
typealias Scorer = (index: Int, real: String, guess: String) -> GameOutcome?

/**
 * The pure state machine of the game rite shared by every game: shuffle, hand-off, the person's
 * secret answer, Andrea's guess, the reveal. Every function is total: a move that does not apply to
 * the current phase returns the state unchanged, so a double tap can never corrupt a game.
 */
object Ritual {
    /**
     * A new game over `needsGuess.size` cards, starting with the shuffle.
     *
     * @throws IllegalArgumentException if there are no cards.
     */
    fun start(
        order: TurnOrder,
        needsGuess: List<Boolean>,
    ): RitualState {
        require(needsGuess.isNotEmpty()) { "A game needs at least one card" }
        return RitualState(order = order, items = needsGuess.map { RitualItem(needsGuess = it) })
    }

    /** The shuffle animation ended: the phone goes to the person for the first card. */
    fun shuffleDone(state: RitualState): RitualState =
        if (state.phase != RitualPhase.Shuffle) state else state.copy(phase = personTurnAt(state, 0))

    /** The covered phone was unlocked by whoever it was passed to. */
    fun unlock(state: RitualState): RitualState {
        val p = state.phase as? RitualPhase.HandOff ?: return state
        return state.copy(phase = RitualPhase.Answer(p.to, p.index))
    }

    /** The current player answered the current card with [value]. */
    fun answer(
        state: RitualState,
        value: String,
        scorer: Scorer,
    ): RitualState {
        val p = state.phase as? RitualPhase.Answer ?: return state
        val i = p.index
        val item = state.items[i]
        return when (p.player) {
            Player.PERSON -> {
                val items = state.items.replace(i, item.copy(real = value, skipped = false))
                afterPersonTurn(state.copy(items = items), i)
            }
            Player.ANDREA -> {
                val real = item.real ?: return state
                val outcome = scorer(i, real, value)
                val items = state.items.replace(i, item.copy(guess = value, outcome = outcome))
                afterAndreaTurn(state.copy(items = items), i)
            }
        }
    }

    /**
     * The current player skipped the card (or its timer ran out). For the person the card is dropped
     * from the game; for Andrea it counts as a miss.
     */
    fun skip(state: RitualState): RitualState {
        val p = state.phase as? RitualPhase.Answer ?: return state
        val i = p.index
        val item = state.items[i]
        return when (p.player) {
            Player.PERSON -> {
                val items = state.items.replace(i, item.copy(real = null, skipped = true))
                afterPersonTurn(state.copy(items = items), i)
            }
            Player.ANDREA -> {
                if (item.real == null) return state
                val items = state.items.replace(i, item.copy(guess = null, outcome = GameOutcome.MISS))
                afterAndreaTurn(state.copy(items = items), i)
            }
        }
    }

    /** The person judged the revealed card (free-text answers). */
    fun judge(
        state: RitualState,
        outcome: GameOutcome,
    ): RitualState {
        val p = state.phase as? RitualPhase.Reveal ?: return state
        val item = state.items[p.index]
        if (!item.needsGuess || item.skipped) return state
        return state.copy(items = state.items.replace(p.index, item.copy(outcome = outcome)))
    }

    /** Leaves the reveal of the current card. Refused while the card still waits for a verdict. */
    fun next(state: RitualState): RitualState {
        val p = state.phase as? RitualPhase.Reveal ?: return state
        val item = state.items[p.index]
        if (item.needsGuess && item.outcome == null) return state
        return when (state.order) {
            TurnOrder.PER_CARD -> state.copy(phase = personTurnAt(state, p.index + 1))
            TurnOrder.BLOCK -> state.copy(phase = revealAt(state, p.index + 1))
        }
    }

    /** Ends the game now (the cards already completed keep their results). */
    fun finish(state: RitualState): RitualState = state.copy(phase = RitualPhase.Finished)

    private fun afterPersonTurn(
        state: RitualState,
        i: Int,
    ): RitualState {
        val item = state.items[i]
        val phase =
            when (state.order) {
                TurnOrder.PER_CARD ->
                    if (!item.skipped && item.needsGuess) RitualPhase.HandOff(Player.ANDREA, i) else personTurnAt(state, i + 1)
                TurnOrder.BLOCK -> {
                    if (i + 1 < state.items.size) {
                        RitualPhase.Answer(Player.PERSON, i + 1)
                    } else {
                        val first = firstPlayable(state, 0)
                        if (first == null) RitualPhase.Finished else RitualPhase.HandOff(Player.ANDREA, first)
                    }
                }
            }
        return state.copy(phase = phase)
    }

    private fun afterAndreaTurn(
        state: RitualState,
        i: Int,
    ): RitualState {
        val phase =
            when (state.order) {
                TurnOrder.PER_CARD -> RitualPhase.Reveal(i)
                TurnOrder.BLOCK -> {
                    val nextCard = firstPlayable(state, i + 1)
                    if (nextCard != null) RitualPhase.Answer(Player.ANDREA, nextCard) else revealAt(state, 0)
                }
            }
        return state.copy(phase = phase)
    }

    /** The person's turn on card [from] (or the end): activities skip the hand-off, done together. */
    private fun personTurnAt(
        state: RitualState,
        from: Int,
    ): RitualPhase {
        if (from >= state.items.size) return RitualPhase.Finished
        return when (state.order) {
            TurnOrder.PER_CARD ->
                if (state.items[from].needsGuess) RitualPhase.HandOff(Player.PERSON, from) else RitualPhase.Answer(Player.PERSON, from)
            TurnOrder.BLOCK -> if (from == 0) RitualPhase.HandOff(Player.PERSON, 0) else RitualPhase.Answer(Player.PERSON, from)
        }
    }

    /** The reveal of the first card at or after [from] that the person did not skip, or the end. */
    private fun revealAt(
        state: RitualState,
        from: Int,
    ): RitualPhase = firstPlayable(state, from)?.let { RitualPhase.Reveal(it) } ?: RitualPhase.Finished

    private fun firstPlayable(
        state: RitualState,
        from: Int,
    ): Int? = (from until state.items.size).firstOrNull { !state.items[it].skipped && state.items[it].real != null }

    private fun <T> List<T>.replace(
        index: Int,
        value: T,
    ): List<T> = toMutableList().also { it[index] = value }
}
