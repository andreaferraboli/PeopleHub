package com.peoplehub.feature.games.regali

import androidx.lifecycle.SavedStateHandle
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.GiftCard
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.engine.RegaliRules
import com.peoplehub.feature.games.play.RitualViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject

/**
 * "Swipe regali": the person swipes the whole deck of gift ideas (yes, no, maybe), then Andrea
 * swipes the same deck as he thinks they did (the skipped gifts are left out by the engine), then
 * the reveals in sequence ([RegaliRules], block order).
 */
@HiltViewModel
class RegaliViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val decks: DeckSource,
        observePerson: ObservePersonUseCase,
        upsertPerson: UpsertPersonUseCase,
        saveGameSession: SaveGameSessionUseCase,
        observeGameAnswers: ObserveGameAnswersUseCase,
        clock: Clock,
    ) : RitualViewModel<GiftCard>(
            savedStateHandle,
            RegaliRules,
            observePerson,
            upsertPerson,
            saveGameSession,
            observeGameAnswers,
            clock,
        ) {
        override suspend fun loadCards(): Result<LocalizedDeck<List<GiftCard>>> = decks.regali().map { deck -> deck.map { it.gifts } }

        override fun categoryOf(card: GiftCard): String = card.category

        override fun isSpicy(card: GiftCard): Boolean = card.spicy
    }
