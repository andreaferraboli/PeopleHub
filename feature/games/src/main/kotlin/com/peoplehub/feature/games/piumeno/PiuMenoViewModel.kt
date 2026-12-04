package com.peoplehub.feature.games.piumeno

import androidx.lifecycle.SavedStateHandle
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.play.RitualViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject

/**
 * "Più/Meno": one statement per card, the person votes more / indifferent / less on every card,
 * then Andrea guesses the votes, then the reveals in sequence ([PiuMenoRules], block order).
 */
@HiltViewModel
class PiuMenoViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val decks: DeckSource,
        observePerson: ObservePersonUseCase,
        upsertPerson: UpsertPersonUseCase,
        saveGameSession: SaveGameSessionUseCase,
        observeGameAnswers: ObserveGameAnswersUseCase,
        clock: Clock,
    ) : RitualViewModel<PiuMenoCard>(
            savedStateHandle,
            PiuMenoRules,
            observePerson,
            upsertPerson,
            saveGameSession,
            observeGameAnswers,
            clock,
        ) {
        override suspend fun loadCards(): Result<LocalizedDeck<List<PiuMenoCard>>> = decks.piuMeno().map { deck -> deck.map { it.cards } }

        override fun categoryOf(card: PiuMenoCard): String = card.category

        override fun isSpicy(card: PiuMenoCard): Boolean = card.spicy
    }
