package com.peoplehub.feature.games.group

import com.peoplehub.core.domain.group.GroupCard
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.deck.DeckSource
import com.peoplehub.feature.games.deck.GiftCard
import com.peoplehub.feature.games.deck.LocalizedDeck
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.deck.PiuMenoDeck
import com.peoplehub.feature.games.deck.PortraitCard
import com.peoplehub.feature.games.deck.PortraitDeck
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloDeck
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.deck.RegaliDeck
import com.peoplehub.feature.games.deck.TrentaseiDeck
import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.engine.PortraitRules
import com.peoplehub.feature.games.engine.QuestoQuelloRules
import com.peoplehub.feature.games.engine.RegaliRules
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GroupDecksTest {
    private val pmNeutral =
        PiuMenoCard(
            id = "pm-121",
            category = "Carattere",
            emoji = "😂",
            forMale = "Risate fino alle lacrime per battute pessime",
            forFemale = "Risate fino alle lacrime per battute pessime",
            trait = "risate fino alle lacrime per battute pessime",
            spicy = false,
        )
    private val pmRomantic =
        PiuMenoCard(
            id = "pm-012",
            category = "Romanticismo",
            emoji = "💐",
            forMale = "Fiori senza un’occasione speciale",
            forFemale = "Fiori senza un’occasione speciale",
            trait = "fiori senza un’occasione speciale",
            spicy = false,
        )
    private val pmSpicy =
        PiuMenoCard(
            id = "pm-072",
            category = "Piccante",
            emoji = "💋",
            forMale = "Baci da togliere il fiato",
            forFemale = "Baci da togliere il fiato",
            trait = "baci da togliere il fiato",
            spicy = true,
        )
    private val pair =
        QuestoQuelloPair(
            id = "qq-001",
            category = "Cibo",
            a = QuestoQuelloChoice("Pizza", "🍕"),
            b = QuestoQuelloChoice("Sushi", "🍣"),
        )
    private val gift =
        GiftCard(
            id = "rg-001",
            category = "Esperienze",
            emoji = "🎟️",
            title = "Biglietti per il concerto del tuo artista preferito",
        )
    private val clue =
        PortraitCard(
            id = "in-067",
            category = "Indizi · Rituali",
            prompt = "Torni da una vacanza con gli amici. Qual è la prima cosa che fai?",
            subject = "Rientro dopo una vacanza",
            options = listOf("Svuoto la valigia", "Mi butto sul letto", "Guardo le foto del viaggio"),
        )
    private val priority =
        PortraitCard(
            id = "pr-001",
            category = "Coppia · Cura",
            prompt = "Domani hai un colloquio importante. Cosa ti aiuterebbe stasera?",
            subject = "Prima di un impegno",
            options = listOf("Fare una prova insieme", "Uscire per distrarmi", "Preparare tutto per domani"),
        )

    private val source =
        object : DeckSource {
            override suspend fun piuMeno(): Result<LocalizedDeck<PiuMenoDeck>> {
                val deck = PiuMenoDeck(cards = listOf(pmNeutral, pmRomantic, pmSpicy))
                return Result.success(LocalizedDeck(play = deck, canonical = deck))
            }

            override suspend fun questoQuello(): Result<LocalizedDeck<QuestoQuelloDeck>> {
                val deck = QuestoQuelloDeck(pairs = listOf(pair))
                return Result.success(LocalizedDeck(play = deck, canonical = deck))
            }

            override suspend fun trentasei(): Result<LocalizedDeck<TrentaseiDeck>> =
                Result.success(LocalizedDeck(TrentaseiDeck(), TrentaseiDeck()))

            override suspend fun regali(): Result<LocalizedDeck<RegaliDeck>> {
                val deck = RegaliDeck(gifts = listOf(gift))
                return Result.success(LocalizedDeck(play = deck, canonical = deck))
            }

            override suspend fun portrait(game: GameType): Result<LocalizedDeck<PortraitDeck>> {
                val deck = PortraitDeck(cards = listOf(if (game == GameType.INDIZI) clue else priority))
                return Result.success(LocalizedDeck(play = deck, canonical = deck))
            }
        }

    @Test
    fun `groupCards keeps Più Meno neutral prompt and categories aligned with PiuMenoRules`() =
        runTest {
            val cards = source.groupCards(GameType.PIU_MENO)
            val expected = listOf(pmNeutral, pmRomantic, pmSpicy)
            assertEquals(expected.map { it.id }, cards.map { it.id })
            cards.zip(expected).forEach { (groupCard, deckCard) ->
                val trait = groupCard as GroupCard.Trait
                assertEquals(PiuMenoRules.prompt(deckCard, null), trait.prompt)
                assertEquals(PiuMenoRules.category(deckCard), trait.category)
                assertEquals(deckCard.trait, trait.trait)
                assertEquals(deckCard.spicy, trait.spicy)
            }
        }

    @Test
    fun `groupCards mirrors canonical prompt and category across the other group games`() =
        runTest {
            val pairCard = source.groupCards(GameType.QUESTO_QUELLO).single()
            assertEquals(QuestoQuelloRules.prompt(pair, null), pairCard.prompt)
            assertEquals(QuestoQuelloRules.category(pair), pairCard.category)

            val giftCard = source.groupCards(GameType.REGALI).single()
            assertEquals(RegaliRules.prompt(gift, null), giftCard.prompt)
            assertEquals(RegaliRules.category(gift), giftCard.category)

            val clueCard = source.groupCards(GameType.INDIZI).single()
            val clueRules = PortraitRules(GameType.INDIZI)
            assertEquals(clueRules.prompt(clue, null), clueCard.prompt)
            assertEquals(clueRules.category(clue), clueCard.category)

            val priorityCard = source.groupCards(GameType.PRIORITA).single()
            val priorityRules = PortraitRules(GameType.PRIORITA)
            assertEquals(priorityRules.prompt(priority, null), priorityCard.prompt)
            assertEquals(priorityRules.category(priority), priorityCard.category)
        }
}
