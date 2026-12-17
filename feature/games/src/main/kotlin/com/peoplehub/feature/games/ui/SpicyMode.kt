package com.peoplehub.feature.games.ui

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

    /** Whether a card with this spicy flag may be dealt. */
    fun admits(cardSpicy: Boolean): Boolean =
        when (this) {
            OFF -> !cardSpicy
            INCLUDED -> true
            ONLY -> cardSpicy
        }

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
