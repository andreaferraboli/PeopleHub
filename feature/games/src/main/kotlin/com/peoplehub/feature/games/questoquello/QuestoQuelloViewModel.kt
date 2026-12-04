package com.peoplehub.feature.games.questoquello

import androidx.lifecycle.SavedStateHandle
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.engine.QuestoQuelloRules
import com.peoplehub.feature.games.play.RitualViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject

/**
 * "Questo o quello" a raffica: the person picks a side of every pair in a row, then Andrea guesses
 * the same pairs (the skipped ones are left out by the engine), then the reveals in sequence
 * ([QuestoQuelloRules], block order).
 */
@HiltViewModel
class QuestoQuelloViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val decks: DeckSource,
        observePerson: ObservePersonUseCase,
        upsertPerson: UpsertPersonUseCase,
        saveGameSession: SaveGameSessionUseCase,
        observeGameAnswers: ObserveGameAnswersUseCase,
        clock: Clock,
    ) : RitualViewModel<QuestoQuelloPair>(
            savedStateHandle,
            QuestoQuelloRules,
            observePerson,
            upsertPerson,
            saveGameSession,
            observeGameAnswers,
            clock,
        ) {
        override suspend fun loadCards(): Result<LocalizedDeck<List<QuestoQuelloPair>>> =
            decks.questoQuello().map { deck -> deck.map { it.pairs } }

        override fun categoryOf(card: QuestoQuelloPair): String = card.category

        override fun isSpicy(card: QuestoQuelloPair): Boolean = card.spicy
    }
