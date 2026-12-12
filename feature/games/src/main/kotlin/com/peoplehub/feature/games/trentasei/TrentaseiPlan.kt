package com.peoplehub.feature.games.trentasei

import com.peoplehub.core.domain.util.GameHistory
import com.peoplehub.feature.games.deck.TrentaseiQuestion

/**
 * The pure logic of the 36 questions, kept out of the ViewModel so it is unit-tested without
 * Android: which questions a game deals and where a chapter starts. The answers' section of the notes
 * is rebuilt in the domain (`TrentaseiNotes`).
 */
internal object TrentaseiPlan {
    const val BONUS_SET = 4

    // Numbers 37..60 belong to the previous bonus deck. Notes are keyed by number, even after an import.
    const val FIRST_BONUS_NUMBER = 61

    /**
     * The questions of a game that starts (or resumes) from [startSet]: every question of that set
     * and the following classic ones, in question order. Selecting [BONUS_SET] plays only that set.
     * Both modes leave out the ones already done with this person
     * ([played], their card ids) unless [replay] is on, in which case they keep their place in question
     * order (not after the new ones, as in the shuffled games). No shuffle and no round limit.
     *
     * A question is done once its answer was saved with the person's verdict; an activity once "Done"
     * was tapped, also with an empty note, because the saved answer is the note itself (possibly empty).
     * A skipped question or activity is never saved, and a question left before the verdict is not
     * done, so both are dealt again ([GameHistory]).
     */
    fun cardsFrom(
        deck: List<TrentaseiQuestion>,
        startSet: Int,
        played: Set<String> = emptySet(),
        replay: Boolean = false,
    ): List<TrentaseiQuestion> =
        GameHistory
            .pool(
                deck.filter { card ->
                    if (startSet == BONUS_SET) card.set == BONUS_SET else card.set in startSet until BONUS_SET
                },
                played,
                replay,
            ) { it.id }
            .sortedBy { it.number }

    /** Whether card [index] is the first one of its set in this game (a new chapter opens). */
    fun isChapterStart(
        cards: List<TrentaseiQuestion>,
        index: Int,
    ): Boolean {
        val card = cards.getOrNull(index) ?: return false
        return index == 0 || cards[index - 1].set != card.set
    }
}
