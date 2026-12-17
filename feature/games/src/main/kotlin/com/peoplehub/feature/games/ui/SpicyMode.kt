package com.peoplehub.feature.games.ui

import com.peoplehub.core.domain.group.admitsCard

/**
 * The three spicy choices of a game's setup: no spicy cards, spicy cards mixed with the others, or
 * spicy cards only.
 */
enum class SpicyMode {
    OFF,
    INCLUDED,
    ONLY,
    ;

    /** Whether spicy cards may be dealt (`spicy` on a group game). */
    val spicy: Boolean get() = this != OFF

    /** Whether only spicy cards are dealt (`spicyOnly` on a group game). */
    val only: Boolean get() = this == ONLY

    /** Whether a card with this spicy flag may be dealt: the same rule as the group games. */
    fun admits(cardSpicy: Boolean): Boolean = admitsCard(spicy, only, cardSpicy)

    companion object {
        /** The mode of a `spicy` / `spicyOnly` pair; `spicyOnly` without `spicy` reads as [OFF]. */
        fun of(
            spicy: Boolean,
            only: Boolean,
        ): SpicyMode =
            when {
                !spicy -> OFF
                only -> ONLY
                else -> INCLUDED
            }
    }
}
