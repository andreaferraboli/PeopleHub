package com.peoplehub.feature.games.regali

import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.RegaliRules
import com.peoplehub.feature.games.engine.RitualItem
import com.peoplehub.feature.games.ui.SwipeAnswers

/**
 * The pure rules of the "Swipe regali" screen: which way a swipe answers (on the shared
 * [com.peoplehub.feature.games.ui.SwipeAnswerCard]), which cards are still in the stack, which
 * gifts are "safe". Kept apart from the composables so they are unit-tested.
 */
internal object RegaliLogic {
    /** Right = yes, left = no, up = maybe. */
    val answers: SwipeAnswers =
        SwipeAnswers(
            right = RegaliRules.YES,
            left = RegaliRules.NO,
            up = RegaliRules.MAYBE,
        )

    /**
     * The card indices still to swipe for [player], starting at the current [index], at most
     * [depth] of them: every card for the person, only the ones the person answered for Andrea.
     */
    fun upcoming(
        items: List<RitualItem>,
        player: Player,
        index: Int,
        depth: Int,
    ): List<Int> =
        (index until items.size)
            .asSequence()
            .filter { player == Player.PERSON || items[it].isAnswered }
            .take(depth)
            .toList()

    /** The cards that take part in the reveal ([RitualItem.isAnswered]: answered by the person, not skipped), in order. */
    fun playable(items: List<RitualItem>): List<Int> = items.indices.filter { items[it].isAnswered }

    /** The "safe" gifts: both the person and Andrea said yes. */
    fun safe(items: List<RitualItem>): List<Int> =
        items.indices.filter { items[it].isAnswered && items[it].real == RegaliRules.YES && items[it].guess == RegaliRules.YES }
}
