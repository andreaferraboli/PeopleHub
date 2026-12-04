package com.peoplehub.feature.games.deck

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

/**
 * Every English deck in `assets/games/en/` mirrors its Italian deck in `assets/games/`: the same
 * cards (ids), the same non-text fields (category, emoji, spicy, number, set, kind, timer), and every
 * text field translated, none blank. The Italian deck is what gets saved, matched by id, so a drifted
 * field would play one card and save another. Reads the asset files of the module directly.
 */
class DeckTranslationsTest {
    private fun read(path: String): JsonObject {
        val file = File(ASSETS, path)
        assertTrue(file.isFile) { "missing deck $file" }
        return Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }

    @ParameterizedTest
    @ValueSource(strings = ["piu_meno", "questo_quello", "trentasei", "regali"])
    fun `the English deck has the cards and the non-text fields of the Italian one, with every text translated`(name: String) {
        val italian = read("$name.json")
        val english = read("en/$name.json")
        val listKey = LIST_KEYS.getValue(name)
        val textPaths = TEXT_PATHS.getValue(name)

        assertEquals(italian.keys, english.keys, "$name: top-level fields")
        italian.keys.filter { it != listKey }.forEach { key -> assertEquals(italian[key], english[key], "$name: $key") }

        val italianCards = italian.getValue(listKey).jsonArray.map { it.jsonObject }
        val englishCards = english.getValue(listKey).jsonArray.map { it.jsonObject }
        val englishIds = englishCards.map { it.id() }
        assertEquals(englishIds.size, englishIds.toSet().size, "$name: repeated ids in the English deck")
        assertEquals(italianCards.map { it.id() }.toSet(), englishIds.toSet(), "$name: card ids")

        val englishById = englishCards.associateBy { it.id() }
        italianCards.forEach { card ->
            compare("$name/${card.id()}", "", card, englishById.getValue(card.id()), textPaths)
        }
    }

    /** Walks [italian] and [english] together: text paths must be non-blank strings, the rest equal. */
    private fun compare(
        where: String,
        path: String,
        italian: JsonElement,
        english: JsonElement,
        textPaths: Set<String>,
    ) {
        when {
            path in textPaths -> {
                val text = (english as? JsonPrimitive)?.takeIf { it.isString }?.content
                assertTrue(!text.isNullOrBlank()) { "$where: $path is not translated" }
            }
            italian is JsonObject && english is JsonObject -> {
                assertEquals(italian.keys, english.keys, "$where: fields of '$path'")
                italian.keys.forEach { key ->
                    val child = if (path.isEmpty()) key else "$path.$key"
                    compare(where, child, italian.getValue(key), english.getValue(key), textPaths)
                }
            }
            else -> assertEquals(italian, english, "$where: $path must stay as in the Italian deck")
        }
    }

    private fun JsonObject.id(): String = getValue("id").jsonPrimitive.content

    private companion object {
        val ASSETS = File("src/main/assets/games")

        val LIST_KEYS = mapOf("piu_meno" to "cards", "questo_quello" to "pairs", "trentasei" to "questions", "regali" to "gifts")

        /** The translated fields of each deck, as dotted paths inside a card. */
        val TEXT_PATHS =
            mapOf(
                "piu_meno" to setOf("forMale", "forFemale", "trait"),
                "questo_quello" to setOf("a.label", "b.label"),
                "trentasei" to setOf("forMale", "forFemale"),
                "regali" to setOf("title"),
            )
    }
}
