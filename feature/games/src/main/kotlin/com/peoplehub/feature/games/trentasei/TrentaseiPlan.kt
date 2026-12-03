package com.peoplehub.feature.games.trentasei

import com.peoplehub.core.domain.model.Gender
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.engine.TrentaseiRules
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The pure logic of the 36 questions, kept out of the ViewModel so it is unit-tested without
 * Android: which questions a game deals, where a chapter starts and the block written in the notes.
 */
internal object TrentaseiPlan {
    /** Date of the notes block, always Italian like the notes themselves ("3 dicembre 2026"). */
    private val NOTES_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN)

    /**
     * The questions of a game that starts (or resumes) from [startSet]: every question of that set
     * and the following ones, in question order. No shuffle and no round limit.
     */
    fun cardsFrom(
        deck: List<TrentaseiQuestion>,
        startSet: Int,
    ): List<TrentaseiQuestion> = deck.filter { it.set >= startSet }.sortedBy { it.number }

    /** Whether card [index] is the first one of its set in this game (a new chapter opens). */
    fun isChapterStart(
        cards: List<TrentaseiQuestion>,
        index: Int,
    ): Boolean {
        val card = cards.getOrNull(index) ?: return false
        return index == 0 || cards[index - 1].set != card.set
    }

    /**
     * The answered questions of [state] in play order, with the question as it was shown to a
     * person of [gender] and the person's answer (for the activities, the note, possibly empty).
     */
    fun noteEntries(
        cards: List<TrentaseiQuestion>,
        state: RitualState,
        gender: Gender?,
    ): List<TrentaseiRules.NoteEntry> =
        state.completedIndices.mapNotNull { i ->
            val card = cards.getOrNull(i) ?: return@mapNotNull null
            val answer = state.items[i].real ?: return@mapNotNull null
            TrentaseiRules.NoteEntry(
                number = card.number,
                question = TrentaseiRules.prompt(card, gender),
                answer = answer,
            )
        }

    /** [today] as written in the notes block. */
    fun notesDate(today: LocalDate): String = today.format(NOTES_DATE)

    /** The block appended to the person's notes, or `null` when nothing worth keeping was answered. */
    fun notesBlock(
        cards: List<TrentaseiQuestion>,
        state: RitualState,
        gender: Gender?,
        today: LocalDate,
    ): String? = TrentaseiRules.notesBlock(notesDate(today), noteEntries(cards, state, gender))
}
