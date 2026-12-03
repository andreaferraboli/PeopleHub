package com.peoplehub.feature.games.trentasei

import androidx.lifecycle.SavedStateHandle
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.engine.TrentaseiRules
import com.peoplehub.feature.games.play.GameSetup
import com.peoplehub.feature.games.play.RitualViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * "36 domande": the questions in order, three sets, one at a time ([TrentaseiRules]). The person
 * answers in free text (or says it out loud), Andrea guesses, the person judges the guess; the
 * activities are done together with a timer and an optional note. A game starts (or resumes) from the
 * set chosen in the setup and the answers are appended to the person's notes.
 */
@HiltViewModel
class TrentaseiViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val decks: DeckSource,
        observePerson: ObservePersonUseCase,
        upsertPerson: UpsertPersonUseCase,
        saveGameSession: SaveGameSessionUseCase,
        clock: Clock,
    ) : RitualViewModel<TrentaseiQuestion>(
            savedStateHandle,
            TrentaseiRules,
            observePerson,
            upsertPerson,
            saveGameSession,
            clock,
        ) {
        override suspend fun loadCards(): Result<List<TrentaseiQuestion>> {
            return decks.trentasei().map { it.questions }
        }

        override fun categoryOf(card: TrentaseiQuestion): String = "Set ${card.set}"

        override fun isSpicy(card: TrentaseiQuestion): Boolean = false

        override fun pickCards(
            deck: List<TrentaseiQuestion>,
            setup: GameSetup,
        ): List<TrentaseiQuestion> = TrentaseiPlan.cardsFrom(eligible(deck, setup), setup.startSet)

        override fun availableCount(
            deck: List<TrentaseiQuestion>,
            setup: GameSetup,
        ): Int = TrentaseiPlan.cardsFrom(eligible(deck, setup), setup.startSet).size

        override fun notesBlock(
            cards: List<TrentaseiQuestion>,
            state: RitualState,
            gender: Gender?,
            today: LocalDate,
        ): String? = TrentaseiPlan.notesBlock(cards, state, gender, today)
    }
