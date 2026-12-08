package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Interest

/**
 * Pure rule that turns a person's game answers into entries of their interests, so what they said in
 * a game stays on their profile (and visible to the MCP server) like anything typed by hand.
 *
 * Each category gets one entry keyed `"🎲 <category>"`. Its value lists the category's facts, most
 * recent first, joined with [SEPARATOR]. The original games keep at most [MAX_FACTS] per category.
 * Indizi, Album and Priorità each have their own categories and keep every fact in them.
 * A card answered more than once counts once, with its latest answer; if that answer has no
 * [GameAnswer.fact], the card adds nothing, so an outdated fact never lingers.
 *
 * Only the `🎲` entries of the categories found in the answers are rewritten, in place, and a category
 * whose cards no longer carry any fact loses its entry. Every other entry (typed by hand, or a game
 * category the answers do not mention) stays untouched and in order. New categories are appended at
 * the end, the most recently played first.
 */
object GameProjection {
    /** Prefix of the interest keys owned by the games. */
    const val INTEREST_PREFIX: String = "🎲 "

    /** The most facts one category entry holds for the original games. */
    const val MAX_FACTS: Int = 12

    /** The separator between the facts of one entry. */
    const val SEPARATOR: String = " · "

    private val completeCategoryGames = setOf(GameType.INDIZI, GameType.ALBUM, GameType.PRIORITA)

    /** The interest key of [category]. */
    fun keyFor(category: String): String = INTEREST_PREFIX + category

    /** [interests] with the game entries recomputed from [answers], the person's whole game history. */
    fun project(
        interests: List<Interest>,
        answers: List<GameAnswer>,
    ): List<Interest> {
        val byCategory =
            answers
                .groupBy { it.game to it.itemId }
                .values
                .map { versions -> versions.maxBy { it.at } }
                .groupBy { it.category }
        // Key -> new value; a null value removes the entry.
        val values: Map<String, String?> =
            byCategory.entries.associate { (category, cards) -> keyFor(category) to factsOf(cards) }

        val written = mutableSetOf<String>()
        val kept =
            interests.mapNotNull { interest ->
                when {
                    interest.key !in values -> interest
                    // A duplicate of an entry already rewritten is dropped.
                    !written.add(interest.key) -> null
                    else -> values[interest.key]?.let { Interest(interest.key, it) }
                }
            }
        val newest = byCategory.mapValues { (_, cards) -> cards.maxOf { it.at } }
        val appended =
            newest.keys
                .sortedWith(compareByDescending<String> { newest.getValue(it) }.thenBy { it })
                .mapNotNull { category ->
                    val key = keyFor(category)
                    values[key]?.takeIf { key !in written }?.let { Interest(key, it) }
                }
        return kept + appended
    }

    private fun factsOf(cards: List<GameAnswer>): String? {
        val limit = if (cards.all { it.game in completeCategoryGames }) cards.size else MAX_FACTS
        return cards
            .mapNotNull { card ->
                val fact = card.fact.orEmpty().trim()
                if (fact.isEmpty()) null else card.at to fact
            }.sortedByDescending { it.first }
            .take(limit)
            .joinToString(SEPARATOR) { it.second }
            .ifEmpty { null }
    }
}
