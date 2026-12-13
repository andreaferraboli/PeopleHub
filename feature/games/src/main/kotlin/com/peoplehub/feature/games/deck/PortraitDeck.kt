package com.peoplehub.feature.games.deck

import kotlinx.serialization.Serializable

@Serializable
data class PortraitDeck(
    val cards: List<PortraitCard>,
)

/** Options keep the same order in every translation because answers store their positions. */
@Serializable
data class PortraitCard(
    val id: String,
    val category: String,
    val prompt: String,
    val subject: String,
    val options: List<String> = emptyList(),
    val spicy: Boolean = false,
)
