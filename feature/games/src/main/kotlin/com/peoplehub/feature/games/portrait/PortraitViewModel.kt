package com.peoplehub.feature.games.portrait

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.usecase.ObserveGameAnswersUseCase
import com.peoplehub.core.domain.usecase.ObservePersonUseCase
import com.peoplehub.core.domain.usecase.SaveGameSessionUseCase
import com.peoplehub.core.domain.usecase.UpsertPersonUseCase
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.deck.PortraitCard
import com.peoplehub.feature.games.engine.PortraitRules
import com.peoplehub.feature.games.navigation.GamePlayRoute
import com.peoplehub.feature.games.play.RitualViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject

@HiltViewModel
internal class PortraitViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val decks: DeckSource,
        observePerson: ObservePersonUseCase,
        upsertPerson: UpsertPersonUseCase,
        saveGameSession: SaveGameSessionUseCase,
        observeGameAnswers: ObserveGameAnswersUseCase,
        clock: Clock,
    ) : RitualViewModel<PortraitCard>(
            savedStateHandle,
            PortraitRules(checkNotNull(GameType.fromKey(savedStateHandle.toRoute<GamePlayRoute>().game))),
            observePerson,
            upsertPerson,
            saveGameSession,
            observeGameAnswers,
            clock,
        ) {
        val game: GameType get() = rules.type

        override val roundOptions = listOf(4, 8, 12)

        override suspend fun loadCards(): Result<LocalizedDeck<List<PortraitCard>>> =
            decks.portrait(game).map { deck -> deck.map { it.cards } }

        override fun categoryOf(card: PortraitCard): String = card.category

        override fun isSpicy(card: PortraitCard): Boolean = card.spicy
    }
