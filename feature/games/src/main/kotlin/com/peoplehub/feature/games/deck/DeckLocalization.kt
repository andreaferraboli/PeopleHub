package com.peoplehub.feature.games.deck

/**
 * Lays a translated deck over the Italian one. Pure (no Android): the asset reading lives in
 * [AssetDeckSource].
 *
 * The Italian deck is canonical: it decides which cards exist, their order and every non-text field
 * (category, emoji, spicy, number, set, kind, timer). A translated card only lends its text, matched
 * by id; a card missing from the translation (or a translation that is missing or unreadable) is
 * played in Italian.
 */
object DeckLocalization {
    /** The folder under `assets/games/` of the translated decks for an app in [language]; `null` = Italian. */
    fun translationFolder(language: String): String? = if (language.equals(ITALIAN, ignoreCase = true)) null else ENGLISH

    /** [canonical] with the text of [translated] (Più/Meno). */
    fun piuMeno(
        canonical: PiuMenoDeck,
        translated: PiuMenoDeck?,
    ): PiuMenoDeck =
        canonical.copy(
            cards =
                overlay(canonical.cards, translated?.cards, PiuMenoCard::id) { card, t ->
                    card.copy(forMale = t.forMale, forFemale = t.forFemale, trait = t.trait)
                },
        )

    /** [canonical] with the text of [translated] (Questo o quello). */
    fun questoQuello(
        canonical: QuestoQuelloDeck,
        translated: QuestoQuelloDeck?,
    ): QuestoQuelloDeck =
        canonical.copy(
            pairs =
                overlay(canonical.pairs, translated?.pairs, QuestoQuelloPair::id) { card, t ->
                    card.copy(a = card.a.copy(label = t.a.label), b = card.b.copy(label = t.b.label))
                },
        )

    /** [canonical] with the text of [translated] (the 36 questions). */
    fun trentasei(
        canonical: TrentaseiDeck,
        translated: TrentaseiDeck?,
    ): TrentaseiDeck =
        canonical.copy(
            questions =
                overlay(canonical.questions, translated?.questions, TrentaseiQuestion::id) { card, t ->
                    card.copy(forMale = t.forMale, forFemale = t.forFemale)
                },
        )

    /** [canonical] with the text of [translated] (Swipe regali). */
    fun regali(
        canonical: RegaliDeck,
        translated: RegaliDeck?,
    ): RegaliDeck =
        canonical.copy(
            gifts = overlay(canonical.gifts, translated?.gifts, GiftCard::id) { card, t -> card.copy(title = t.title) },
        )

    fun portrait(
        canonical: PortraitDeck,
        translated: PortraitDeck?,
    ): PortraitDeck =
        canonical.copy(
            cards =
                overlay(canonical.cards, translated?.cards, PortraitCard::id) { card, t ->
                    if (card.options.size == t.options.size) {
                        card.copy(prompt = t.prompt, subject = t.subject, options = t.options)
                    } else {
                        card
                    }
                },
        )

    private fun <C> overlay(
        canonical: List<C>,
        translated: List<C>?,
        id: (C) -> String,
        withText: (C, C) -> C,
    ): List<C> {
        if (translated.isNullOrEmpty()) return canonical
        val byId = translated.associateBy(id)
        return canonical.map { card -> byId[id(card)]?.let { withText(card, it) } ?: card }
    }

    private const val ITALIAN = "it"
    private const val ENGLISH = "en"
}
