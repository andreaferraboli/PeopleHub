package com.peoplehub.feature.games.ui

import com.peoplehub.feature.games.deck.DeckParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File

class CategoryLabelsTest {
    private fun deck(name: String): String = File("src/main/assets/games/$name.json").readText()

    @Test
    fun `every category of the bundled decks has a translated label`() {
        val piuMeno = DeckParser.parsePiuMeno(deck("piu_meno")).getOrThrow()
        val questoQuello = DeckParser.parseQuestoQuello(deck("questo_quello")).getOrThrow()
        val regali = DeckParser.parseRegali(deck("regali")).getOrThrow()
        val categories =
            piuMeno.cards.map { it.category } + questoQuello.pairs.map { it.category } + regali.gifts.map { it.category }

        val missing = categories.distinct().filter { CategoryLabels.labelRes(it) == null }

        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun `every category of the bundled portrait decks has a translated label`() {
        val categories =
            listOf("indizi" to true, "album" to false, "priorita" to true).flatMap { (name, hasOptions) ->
                DeckParser
                    .parsePortrait(deck(name), hasOptions)
                    .getOrThrow()
                    .cards
                    .map { it.category }
            }

        val missing = categories.distinct().filter { CategoryLabels.labelRes(it) == null }

        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun `an unknown category has no label and is shown as it is`() {
        assertNull(CategoryLabels.labelRes("Set 2"))
    }
}
