package com.peoplehub.feature.games.deck

import kotlinx.serialization.json.Json

/**
 * Parses the game decks. Pure (no Android): the asset reading lives in [AssetDeckSource].
 *
 * Unknown fields are ignored, so a newer deck file never breaks an older app. Cards with a blank id
 * or blank text are dropped, and a repeated id keeps only its first card (ids are what the answers
 * history is keyed on). A malformed file is a failed [Result], never an exception.
 */
object DeckParser {
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

    fun parsePortrait(
        text: String,
        hasOptions: Boolean,
    ): Result<PortraitDeck> =
        runCatching {
            val deck = json.decodeFromString<PortraitDeck>(text)
            deck.copy(
                cards =
                    deck.cards
                        .filter { card ->
                            val validText = listOf(card.id, card.prompt, card.subject, card.category).none(String::isBlank)
                            val validOptions =
                                if (hasOptions) {
                                    card.options.size in 3..5 &&
                                        card.options.distinct().size == card.options.size &&
                                        card.options.none(String::isBlank)
                                } else {
                                    card.options.isEmpty()
                                }
                            validText && validOptions
                        }.distinctBy { it.id },
            )
        }

    /** Parses `piu_meno.json`. */
    fun parsePiuMeno(text: String): Result<PiuMenoDeck> =
        runCatching {
            val deck = json.decodeFromString(PiuMenoDeck.serializer(), text)
            deck.copy(
                cards =
                    deck.cards
                        .filter { it.id.isNotBlank() && it.forMale.isNotBlank() && it.forFemale.isNotBlank() && it.trait.isNotBlank() }
                        .distinctBy { it.id },
            )
        }

    /** Parses `questo_quello.json`. */
    fun parseQuestoQuello(text: String): Result<QuestoQuelloDeck> =
        runCatching {
            val deck = json.decodeFromString(QuestoQuelloDeck.serializer(), text)
            deck.copy(
                pairs =
                    deck.pairs
                        .filter { it.id.isNotBlank() && it.a.label.isNotBlank() && it.b.label.isNotBlank() }
                        .distinctBy { it.id },
            )
        }

    /** Parses `trentasei.json`; questions come back ordered by [TrentaseiQuestion.number]. */
    fun parseTrentasei(text: String): Result<TrentaseiDeck> =
        runCatching {
            val deck = json.decodeFromString(TrentaseiDeck.serializer(), text)
            deck.copy(
                questions =
                    deck.questions
                        .filter { it.id.isNotBlank() && it.forMale.isNotBlank() && it.forFemale.isNotBlank() }
                        .distinctBy { it.id }
                        .sortedBy { it.number },
            )
        }

    /** Parses `regali.json`. */
    fun parseRegali(text: String): Result<RegaliDeck> =
        runCatching {
            val deck = json.decodeFromString(RegaliDeck.serializer(), text)
            deck.copy(
                gifts =
                    deck.gifts
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        .distinctBy { it.id },
            )
        }
}
