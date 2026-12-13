package com.peoplehub.feature.games.group

import com.peoplehub.core.domain.group.GroupCard
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.deck.DeckSource

/** Group imports only ever use the Italian side of each asset, including in English. */
internal suspend fun DeckSource.groupCards(game: GameType): List<GroupCard> =
    when (game) {
        GameType.QUESTO_QUELLO ->
            questoQuello().getOrThrow().canonical.pairs.map {
                GroupCard.Pair(it.id, it.category, it.a.label, it.b.label, it.spicy)
            }
        GameType.INDIZI, GameType.PRIORITA ->
            portrait(game).getOrThrow().canonical.cards.map {
                GroupCard.Portrait(game, it.id, it.category, it.prompt, it.subject, it.options, it.spicy)
            }
        GameType.REGALI ->
            regali().getOrThrow().canonical.gifts.map {
                GroupCard.Gift(it.id, it.title, it.spicy)
            }
        GameType.PIU_MENO ->
            piuMeno().getOrThrow().canonical.cards.map {
                GroupCard.Trait(it.id, it.category, it.forMale, it.trait, it.spicy)
            }
        GameType.ALBUM, GameType.TRENTASEI -> error("Unsupported group game")
    }
