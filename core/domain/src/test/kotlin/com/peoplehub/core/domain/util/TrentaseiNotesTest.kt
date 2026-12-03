package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

class TrentaseiNotesTest {
    private val zone = ZoneId.of("Europe/Rome")
    private val numbers = (1..36).associateBy { "q36-%02d".format(it) }

    /** Noon in Rome of 2026-12-[day], as epoch millis. */
    private fun dec(day: Int): Long = Instant.parse("2026-12-%02dT11:00:00Z".format(day)).toEpochMilli()

    private fun answer(
        number: Int,
        real: String?,
        at: Long,
        prompt: String = "Domanda $number?",
        game: GameType = GameType.TRENTASEI,
    ) = GameAnswer(
        id = "$number@$at",
        personId = "p",
        sessionId = "s-$at",
        game = game,
        itemId = "q36-%02d".format(number),
        category = "36 domande · Set I",
        prompt = prompt,
        real = real,
        guess = null,
        outcome = null,
        fact = null,
        at = at,
    )

    private fun rebuild(
        notes: String,
        vararg history: GameAnswer,
    ): String = TrentaseiNotes.rebuild(notes, history.toList(), numbers, zone)

    @Test
    fun `first match - the section becomes the notes, one line per question in question order`() {
        val notes = rebuild("", answer(4, "Al mare", dec(3) + 1), answer(1, "Mia nonna", dec(3)))

        assertEquals(
            "🎲 36 domande\n" +
                "1. Domanda 1? (3 dicembre 2026): Mia nonna\n" +
                "4. Domanda 4? (3 dicembre 2026): Al mare",
            notes,
        )
    }

    @Test
    fun `first match - the section is appended after the hand-written notes`() {
        val notes = rebuild("Ama il jazz.\nAllergica ai gatti.\n\n", answer(1, "Mia nonna", dec(3)))

        assertEquals("Ama il jazz.\nAllergica ai gatti.\n\n🎲 36 domande\n1. Domanda 1? (3 dicembre 2026): Mia nonna", notes)
    }

    @Test
    fun `a rematch with a changed answer replaces the line in place and keeps the text around it`() {
        val first = rebuild("Prima.\n\nIn mezzo.", answer(1, "Mia nonna", dec(3)), answer(2, "No", dec(3) + 1))
        val withMore = "$first\n\nScritto dopo."

        val notes =
            rebuild(
                withMore,
                answer(1, "Mia nonna", dec(3)),
                answer(2, "No", dec(3) + 1),
                answer(1, "Mio nonno", dec(10)),
            )

        assertEquals(
            "Prima.\n\nIn mezzo.\n\n🎲 36 domande\n" +
                "1. Domanda 1? (10 dicembre 2026): Mio nonno\n" +
                "2. Domanda 2? (3 dicembre 2026): No\n\n" +
                "Scritto dopo.",
            notes,
        )
    }

    @Test
    fun `the old dated blocks are absorbed into one section, the latest answer per question wins`() {
        val old =
            "Ama il jazz.\n\n" +
                "36 domande, 3 dicembre 2026:\n" +
                "1. Domanda 1?: Mia nonna\n" +
                "2. Domanda 2?: No\n\n" +
                "Regalo: un libro.\n\n" +
                "36 domande, 10 dicembre 2026:\n" +
                "1. Domanda 1?: Mio nonno"

        val notes =
            rebuild(
                old,
                answer(1, "Mia nonna", dec(3)),
                answer(2, "No", dec(3) + 1),
                answer(1, "Mio nonno", dec(10)),
            )

        assertEquals(
            "Ama il jazz.\n\n🎲 36 domande\n" +
                "1. Domanda 1? (10 dicembre 2026): Mio nonno\n" +
                "2. Domanda 2? (3 dicembre 2026): No\n\n" +
                "Regalo: un libro.",
            notes,
        )
    }

    @Test
    fun `old blocks without a history behind them keep their text, the most recent by date`() {
        val old =
            "36 domande, 10 dicembre 2026:\n" +
                "1. Chi a cena?: Mio nonno\n\n" +
                "36 domande, 3 dicembre 2026:\n" +
                "1. Chi a cena?: Mia nonna\n" +
                "5. Che cosa: quale: Il mare"

        val notes = rebuild(old)

        assertEquals(
            "🎲 36 domande\n" +
                "1. Chi a cena? (10 dicembre 2026): Mio nonno\n" +
                "5. Che cosa (3 dicembre 2026): quale: Il mare",
            notes,
        )
        // Rebuilding the section with no history keeps it as it is.
        assertEquals(notes, rebuild(notes))
    }

    @Test
    fun `hand-written text is never touched, also when it looks like a header without entries`() {
        val old =
            "Note sparse.\n" +
                "36 domande, una serata:\n" +
                "da rifare\n\n" +
                "36 domande, 3 dicembre 2026:\n" +
                "1. Domanda 1?: Una risposta\n" +
                "che continuava qui\n" +
                "Fine."

        val notes = rebuild(old, answer(1, "Una risposta\nche continuava qui", dec(3)))

        assertEquals(
            "Note sparse.\n" +
                "36 domande, una serata:\n" +
                "da rifare\n\n" +
                "🎲 36 domande\n" +
                "1. Domanda 1? (3 dicembre 2026): Una risposta che continuava qui\n\n" +
                // The continuation of a multi-line answer was not an entry: it stays as text.
                "che continuava qui\n" +
                "Fine.",
            notes,
        )
    }

    @Test
    fun `the rebuild is idempotent`() {
        val history = arrayOf(answer(1, "Mia nonna", dec(3)), answer(3, "Sì", dec(3) + 1))
        val once = rebuild("Testo.\n\n36 domande, 3 dicembre 2026:\n1. Domanda 1?: Mia nonna\n\nAltro.", *history)

        assertEquals(once, rebuild(once, *history))
    }

    @Test
    fun `an activity done without a note keeps the line it had, blank answers add nothing`() {
        val first = rebuild("", answer(11, "Ci siamo guardati a lungo", dec(3)))

        val notes = rebuild(first, answer(11, "Ci siamo guardati a lungo", dec(3)), answer(11, "", dec(10)), answer(12, "  ", dec(10)))

        assertEquals("🎲 36 domande\n11. Domanda 11? (3 dicembre 2026): Ci siamo guardati a lungo", notes)
    }

    @Test
    fun `answers of other games and of unknown cards are left out, no section without answers`() {
        val other = answer(1, "Sì", dec(3), game = GameType.PIU_MENO)
        val unknown = answer(1, "Sì", dec(3)).copy(itemId = "q36-99")

        assertEquals("Ama il jazz.", rebuild("Ama il jazz.", other, unknown))
        assertEquals("", rebuild(""))
    }

    @Test
    fun `an empty section left in the notes is dropped`() {
        assertEquals("Prima.\n\nDopo.", rebuild("Prima.\n\n🎲 36 domande\n\nDopo."))
    }

    @Test
    fun `long questions are cut on a word boundary, spoken answers are kept`() {
        val long = "Se potessi scegliere chiunque al mondo, chi vorresti come ospite a cena e perché proprio quella persona?"

        val line = rebuild("", answer(1, "(detta a voce)", dec(3), prompt = long)).lines()[1]

        assertTrue(line.startsWith("1. Se potessi scegliere chiunque al mondo"))
        assertTrue(line.endsWith("… (3 dicembre 2026): (detta a voce)"))
        assertTrue(TrentaseiNotes.shortQuestion(long).length <= TrentaseiNotes.SHORT_QUESTION_MAX + 1)
        assertEquals("Vorresti essere famoso?", TrentaseiNotes.shortQuestion("  Vorresti   essere famoso? "))
    }
}
