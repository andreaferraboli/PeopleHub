package com.peoplehub.feature.games.deck

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DeckLocalizationTest {
    private val italian =
        PiuMenoDeck(
            cards =
                listOf(
                    PiuMenoCard("pm-001", "Carattere", "😂", "Lei ti fa ridere", "Lui ti fa ridere", "ti fa ridere"),
                    PiuMenoCard("pm-002", "Intimità", "", "Lei ti bacia", "Lui ti bacia", "ti bacia", spicy = true),
                ),
        )

    @Test
    fun `Italian plays the Italian deck, every other language the English translation`() {
        assertNull(DeckLocalization.translationFolder("it"))
        assertEquals("en", DeckLocalization.translationFolder("en"))
        assertEquals("en", DeckLocalization.translationFolder("de"))
    }

    @Test
    fun `a translated card lends only its text, the Italian card keeps everything else`() {
        val english =
            PiuMenoDeck(
                cards = listOf(PiuMenoCard("pm-001", "Character", "🙃", "She laughs", "He laughs", "laughs", spicy = true)),
            )

        val played = DeckLocalization.piuMeno(italian, english)

        assertEquals(
            PiuMenoCard("pm-001", "Carattere", "😂", "She laughs", "He laughs", "laughs"),
            played.cards[0],
        )
        // Missing from the translation: played in Italian.
        assertEquals(italian.cards[1], played.cards[1])
    }

    @Test
    fun `without a translation the Italian deck is played`() {
        assertEquals(italian, DeckLocalization.piuMeno(italian, null))
        assertEquals(italian, DeckLocalization.piuMeno(italian, PiuMenoDeck()))
    }

    @Test
    fun `cards only in the translation are ignored and the Italian order is kept`() {
        val italianQuestions =
            TrentaseiDeck(
                questions =
                    listOf(
                        TrentaseiQuestion("q36-01", number = 1, set = 1, forMale = "Uno", forFemale = "Una"),
                        TrentaseiQuestion("q36-02", 2, 1, kind = "activity", timerSeconds = 60, forMale = "Due", forFemale = "Due"),
                    ),
            )
        val english =
            TrentaseiDeck(
                questions =
                    listOf(
                        TrentaseiQuestion("q36-99", number = 99, set = 3, forMale = "Extra", forFemale = "Extra"),
                        TrentaseiQuestion("q36-02", number = 7, set = 2, forMale = "Two", forFemale = "Two (f)"),
                    ),
            )

        val played = DeckLocalization.trentasei(italianQuestions, english).questions

        assertEquals(listOf("q36-01", "q36-02"), played.map { it.id })
        assertEquals(listOf("Uno", "Two"), played.map { it.forMale })
        assertEquals(TrentaseiQuestion("q36-02", 2, 1, "activity", 60, "Two", "Two (f)"), played[1])
    }

    @Test
    fun `questo o quello takes the labels, regali the title`() {
        val pair = QuestoQuelloPair("qq-001", "Cibo", QuestoQuelloChoice("Pizza", "🍕"), QuestoQuelloChoice("Sushi", "🍣"))
        val pairEn = pair.copy(category = "Food", a = QuestoQuelloChoice("Pizza!", "x"), b = QuestoQuelloChoice("Sushi!", "y"))
        val gift = GiftCard("rg-001", "Esperienze", "🎟️", "Un concerto")

        val giftEn = gift.copy(category = "Experiences", title = "A concert")

        val playedPair = DeckLocalization.questoQuello(QuestoQuelloDeck(pairs = listOf(pair)), QuestoQuelloDeck(pairs = listOf(pairEn)))
        val playedGift = DeckLocalization.regali(RegaliDeck(gifts = listOf(gift)), RegaliDeck(gifts = listOf(giftEn)))

        assertEquals(
            listOf(QuestoQuelloPair("qq-001", "Cibo", QuestoQuelloChoice("Pizza!", "🍕"), QuestoQuelloChoice("Sushi!", "🍣"))),
            playedPair.pairs,
        )
        assertEquals(listOf(gift.copy(title = "A concert")), playedGift.gifts)
    }
}
