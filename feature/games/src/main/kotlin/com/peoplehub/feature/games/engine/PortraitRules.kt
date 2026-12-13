package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameFact
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.util.GameScoring
import com.peoplehub.feature.games.deck.PortraitCard

/** The quiz uses one choice, the couple ranks two, and the family album collects memories. */
internal class PortraitRules(override val type: GameType) : GameRules<PortraitCard> {
    override val order: TurnOrder = TurnOrder.PER_CARD

    override fun itemId(card: PortraitCard): String = card.id

    override fun category(card: PortraitCard): String = card.category

    override fun prompt(
        card: PortraitCard,
        gender: Gender?,
    ): String = card.prompt

    override fun needsGuess(card: PortraitCard): Boolean = type != GameType.ALBUM

    override fun score(
        card: PortraitCard,
        real: String,
        guess: String,
    ): GameOutcome? {
        if (!needsGuess(card)) return null
        return GameScoring.scorePortrait(type, real, guess, card.options.size)
    }

    override fun answerLabel(
        card: PortraitCard,
        answer: String,
    ): RecapAnswer = RecapAnswer.Text(readableAnswer(card, answer))

    override fun gameFact(
        card: PortraitCard,
        real: String,
    ): GameFact? =
        if (type == GameType.ALBUM) {
            real.trim().takeIf(String::isNotBlank)?.let { GameFact.Detail(card.subject, it) }
        } else {
            GameScoring.factPortrait(type, card.subject, card.options, real)
        }

    fun readableAnswer(
        card: PortraitCard,
        answer: String,
    ): String = if (type == GameType.ALBUM) answer.trim() else GameScoring.portraitOptions(type, card.options, answer).joinToString(" → ")
}
