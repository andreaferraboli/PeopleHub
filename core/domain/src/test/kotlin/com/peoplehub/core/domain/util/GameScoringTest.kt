package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameFact
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameScoringTest {
    @Test
    fun `questo o quello scores exact picks and names the chosen side first`() {
        assertEquals(GameOutcome.MATCH, GameScoring.score(GameType.QUESTO_QUELLO, "a", "a"))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.QUESTO_QUELLO, "a", "b"))
        assertEquals(GameFact.Prefers("Pizza", "Sushi"), GameScoring.factQuestoQuello("Pizza", "Sushi", "a"))
        assertEquals("Sushi più di Pizza", GameScoring.factQuestoQuello("Pizza", "Sushi", "b")?.saved)
        assertNull(GameScoring.factQuestoQuello("Pizza", "Sushi", "other"))
    }

    @Test
    fun `piu meno scores distance on the three-step scale and skips neutral facts`() {
        assertEquals(GameOutcome.MATCH, GameScoring.score(GameType.PIU_MENO, "piu", "piu"))
        assertEquals(GameOutcome.CLOSE, GameScoring.score(GameType.PIU_MENO, "piu", "indiff"))
        assertEquals(GameOutcome.CLOSE, GameScoring.score(GameType.PIU_MENO, "indiff", "meno"))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.PIU_MENO, "piu", "meno"))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.PIU_MENO, "bad", "bad"))
        assertEquals("Più: ti fa ridere", GameScoring.factPiuMeno("ti fa ridere", "piu")?.saved)
        assertEquals("Meno: ti fa ridere", GameScoring.factPiuMeno("ti fa ridere", "meno")?.saved)
        assertNull(GameScoring.factPiuMeno("ti fa ridere", "indiff"))
    }

    @Test
    fun `regali scores maybe as close against yes or no and skips maybe facts`() {
        assertEquals(GameOutcome.MATCH, GameScoring.score(GameType.REGALI, "maybe", "maybe"))
        assertEquals(GameOutcome.CLOSE, GameScoring.score(GameType.REGALI, "yes", "maybe"))
        assertEquals(GameOutcome.CLOSE, GameScoring.score(GameType.REGALI, "maybe", "no"))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.REGALI, "yes", "no"))
        assertEquals("Sì: Concerto", GameScoring.factRegali("Concerto", "yes")?.saved)
        assertEquals("No: Concerto", GameScoring.factRegali("Concerto", "no")?.saved)
        assertNull(GameScoring.factRegali("Concerto", "maybe"))
    }

    @Test
    fun `indizi and priorita validate canonical indices and score first-priority close matches`() {
        val options = listOf("Tè", "Acqua", "Caffè")
        assertEquals(GameOutcome.MATCH, GameScoring.score(GameType.INDIZI, "1", "1", options.size))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.INDIZI, "1", "2", options.size))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.INDIZI, "0", "3", options.size))
        assertEquals("Bevanda: Acqua", GameScoring.factPortrait(GameType.INDIZI, "Bevanda", options, "1")?.saved)
        assertNull(GameScoring.factPortrait(GameType.INDIZI, "Bevanda", options, "01"))

        assertEquals(GameOutcome.MATCH, GameScoring.score(GameType.PRIORITA, "2,0", "2,0", options.size))
        assertEquals(GameOutcome.CLOSE, GameScoring.score(GameType.PRIORITA, "2,0", "2,1", options.size))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.PRIORITA, "2,0", "0,2", options.size))
        assertEquals(GameOutcome.MISS, GameScoring.score(GameType.PRIORITA, "2,0", "2,2", options.size))
        assertEquals("Bevanda: Caffè → Tè", GameScoring.factPortrait(GameType.PRIORITA, "Bevanda", options, "2,0")?.saved)
        assertNull(GameScoring.factPortrait(GameType.PRIORITA, "Bevanda", options, "2,3"))
    }

    @Test
    fun `protocol code check accepts canonical codes up to five portrait options and rejects malformed ones`() {
        assertTrue(GameScoring.isValidGroupCode(GameType.INDIZI, "4"))
        assertFalse(GameScoring.isValidGroupCode(GameType.INDIZI, "5"))
        assertFalse(GameScoring.isValidGroupCode(GameType.INDIZI, "+0"))
        assertTrue(GameScoring.isValidGroupCode(GameType.PRIORITA, "4,0"))
        assertFalse(GameScoring.isValidGroupCode(GameType.PRIORITA, "4,4"))
        assertFalse(GameScoring.isValidGroupCode(GameType.PRIORITA, "4,5"))
        assertFalse(GameScoring.isValidGroupCode(GameType.ALBUM, "0"))
    }
}
