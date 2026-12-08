package com.peoplehub.feature.games.deck

import com.peoplehub.core.domain.model.GameType
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.File

class PortraitDeckAssetsTest {
    @ParameterizedTest
    @EnumSource(value = GameType::class, names = ["INDIZI", "ALBUM", "PRIORITA"])
    fun `each new deck has a complete English edition with the same card keys and categories`(type: GameType) {
        val italian = readDeck("${type.key}.json", type)
        val english = readDeck("en/${type.key}.json", type)

        assertTrue(italian.cards.size >= 66)
        assertEquals(italian.cards.map { it.id to it.category }, english.cards.map { it.id to it.category })
        assertEquals(english, DeckLocalization.portrait(italian, english))
        italian.cards.zip(english.cards).forEach { (original, translated) ->
            assertNotEquals(original.prompt, translated.prompt, original.id)
            assertEquals(original.options.size, translated.options.size, original.id)
        }
        if (type != GameType.ALBUM) {
            assertTrue(italian.cards.take(42).all { it.options.size == 3 }, "Published cards keep their three options")
            val expanded = italian.cards.subList(42, 66)
            assertTrue(expanded.all { it.options.size in 4..5 })
            assertEquals(setOf(4, 5), expanded.map { it.options.size }.toSet())
        }
    }

    @Test
    fun `a translation with a missing choice leaves the entire canonical card playable`() {
        val italian = readDeck("indizi.json", GameType.INDIZI)
        val english = readDeck("en/indizi.json", GameType.INDIZI)
        val translated = english.cards.first { it.options.size == 5 }
        val incomplete = translated.copy(options = translated.options.drop(1))

        val localized = DeckLocalization.portrait(italian, PortraitDeck(listOf(incomplete)))

        assertEquals(italian.cards.first { it.id == translated.id }, localized.cards.first { it.id == translated.id })
    }

    private fun readDeck(
        path: String,
        type: GameType,
    ): PortraitDeck {
        val file = File("src/main/assets/games", path)
        val source = file.readText(Charsets.UTF_8)
        val raw = Json.decodeFromString<PortraitDeck>(source)
        val playable = DeckParser.parsePortrait(source, hasOptions = type != GameType.ALBUM).getOrThrow()

        assertEquals(raw, playable, "$path contains invalid or duplicate cards")
        return playable
    }
}
