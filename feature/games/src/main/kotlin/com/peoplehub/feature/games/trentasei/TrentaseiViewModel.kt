package com.peoplehub.feature.games.trentasei

import androidx.lifecycle.SavedStateHandle
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.engine.TrentaseiRules
import com.peoplehub.feature.games.play.GameSetup
import com.peoplehub.feature.games.play.RitualViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject

/**
 * "36 domande": the questions in order, three sets, one at a time ([TrentaseiRules]). The person
 * answers in free text (or says it out loud), Andrea guesses, the person judges the guess; the
 * activities are done together with a timer and an optional note. A game starts (or resumes) from the
 * set chosen in the setup and skips the questions already done with this person ([TrentaseiPlan.cardsFrom]);
 * the answers go into the game's section of the person's notes, rebuilt at every save
 * (`TrentaseiNotes` in the domain).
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
        observeGameAnswers: ObserveGameAnswersUseCase,
        clock: Clock,
    ) : RitualViewModel<TrentaseiQuestion>(
            savedStateHandle,
            TrentaseiRules,
            observePerson,
            upsertPerson,
            saveGameSession,
            observeGameAnswers,
            clock,
        ) {
        override suspend fun loadCards(): Result<LocalizedDeck<List<TrentaseiQuestion>>> =
            decks.trentasei().map { deck -> deck.map { it.questions } }

        override fun categoryOf(card: TrentaseiQuestion): String = "Set ${card.set}"

        override fun isSpicy(card: TrentaseiQuestion): Boolean = false

        override fun pickCards(
            deck: List<TrentaseiQuestion>,
            setup: GameSetup,
            played: Set<String>,
        ): List<TrentaseiQuestion> = TrentaseiPlan.cardsFrom(eligible(deck, setup), setup.startSet, played, setup.replayPlayed)

        /** Every question dealt, no round limit: [pickCards] neither shuffles nor draws, so it counts too. */
        override fun availableCount(
            deck: List<TrentaseiQuestion>,
            setup: GameSetup,
            played: Set<String>,
        ): Int = pickCards(deck, setup, played).size

        override fun notesQuestionNumbers(deck: List<TrentaseiQuestion>): Map<String, Int> = deck.associate { it.id to it.number }
    }
