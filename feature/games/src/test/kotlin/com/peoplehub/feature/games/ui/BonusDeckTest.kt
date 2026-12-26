package com.peoplehub.feature.games.ui

import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.GameRecap
import com.peoplehub.feature.games.engine.RecapAnswer
import com.peoplehub.feature.games.engine.RecapCard
import com.peoplehub.feature.games.engine.RecapPrompt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random

class BonusDeckTest {
    private val cards = listOf(RecapCard(RecapPrompt.Text("A"), RecapAnswer.Text("A"), null))

    @Test
    fun `each game has three distinct challenges even when nothing was judged`() {
        val prompts = GameType.entries.flatMap { bonusDeck(it, GameRecap(), Random(0)).toList() }
        assertEquals(GameType.entries.size * 3, prompts.size)
        assertEquals(prompts.size, prompts.distinct().size)
    }

    @Test
    fun `the bonus starts on theme and only asks about an outcome that happened`() {
        val outcomes =
            listOf(
                GameRecap(matched = cards) to R.string.bonus_match,
                GameRecap(matched = cards, missed = cards) to R.string.bonus_miss,
                GameRecap(matched = cards, missed = cards, close = cards) to R.string.bonus_close,
            )
        repeat(30) { seed ->
            val base = bonusDeck(GameType.INDIZI, GameRecap(), Random(seed)).toSet()
            outcomes.forEach { (recap, expected) ->
                val deck = bonusDeck(GameType.INDIZI, recap, Random(seed))
                assertTrue(deck.first() in base)
                assertEquals(base + expected, deck.toSet())
                assertEquals(deck.size, deck.distinct().size)
            }
        }
    }

    @Test
    fun `both languages cover every bonus without duplicate prompts`() {
        fun keys(folder: String): Set<String> {
            val file = File("src/main/res/$folder/strings_bonus.xml")
            val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            val strings = parser.parse(file).getElementsByTagName("string")
            val items = (0 until strings.length).map { strings.item(it) }
            assertTrue(items.all { it.textContent.isNotBlank() })
            assertEquals(items.size, items.distinctBy { it.textContent }.size)
            return items.map { it.attributes.getNamedItem("name").nodeValue }.toSet()
        }
        assertEquals(keys("values"), keys("values-it"))
    }
}
