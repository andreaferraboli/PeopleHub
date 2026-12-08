package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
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
        val actual = selectedOptions(card, real)
        val predicted = selectedOptions(card, guess)
        return when {
            actual.isEmpty() || predicted.isEmpty() -> GameOutcome.MISS
            actual == predicted -> GameOutcome.MATCH
            type == GameType.PRIORITA && actual.first() == predicted.first() -> GameOutcome.CLOSE
            else -> GameOutcome.MISS
        }
    }

    override fun answerLabel(
        card: PortraitCard,
        answer: String,
    ): RecapAnswer = RecapAnswer.Text(readableAnswer(card, answer))

    override fun gameFact(
        card: PortraitCard,
        real: String,
    ): GameFact? =
        readableAnswer(card, real)
            .takeIf(String::isNotBlank)
            ?.let { GameFact.Detail(card.subject, it) }

    fun readableAnswer(
        card: PortraitCard,
        answer: String,
    ): String = if (type == GameType.ALBUM) answer.trim() else selectedOptions(card, answer).joinToString(" → ")

    private fun selectedOptions(
        card: PortraitCard,
        answer: String,
    ): List<String> {
        val indices = answer.split(',').map { it.toIntOrNull() ?: return emptyList() }
        val positions = if (type == GameType.PRIORITA) 2 else 1
        if (indices.size != positions || indices.distinct().size != positions) return emptyList()
        return indices.map { card.options.getOrNull(it) ?: return emptyList() }
    }
}
