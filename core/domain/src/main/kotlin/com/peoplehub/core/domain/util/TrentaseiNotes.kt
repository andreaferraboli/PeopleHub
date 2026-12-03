package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure rule that keeps the free answers of the 36 questions in the person's notes, in **one** section
 * owned by the game, rebuilt from their whole game history every time a 36 questions match is saved:
 *
 * ```
 * 🎲 36 domande
 * 1. <short question> (<d MMMM yyyy>): <answer>
 * 4. <short question> (<d MMMM yyyy>): <answer>
 * ```
 *
 * - The section starts at a line equal to [HEADER] and runs over the following lines shaped like an
 *   entry (`"<number>. …"`); the first other line (blank or not) ends it. Everything outside it is the
 *   user's text and is never changed, except for the blank lines around a removed block.
 * - One line per question, in question order, with the **latest** non-blank answer of the history
 *   (highest `at`) and its local day: playing a question again replaces its line, it never adds one.
 *   An activity done without a note says nothing, so it keeps the line it had. Line breaks inside an
 *   answer become spaces, so an entry is always one line.
 * - Questions without an answer in the history but with a line in the notes (the section itself, or
 *   a block of the previous version) keep that line, the most recent one by date: text in the notes
 *   is never lost, even when the history behind it is gone (an imported backup does not carry it).
 * - **Migration**: the previous version appended one dated block per match (`"36 domande, <date>:"`
 *   followed by `"<number>. <short question>: <answer>"` lines). Every such block with at least one
 *   entry is absorbed into the section, which takes the place of the first block found. A continuation
 *   line of a multi-line answer in those blocks is not an entry, so it ends the block and stays in the
 *   notes as text.
 * - A notes text without any section or old block gets the section appended after a blank line.
 *
 * The rebuild is idempotent: rebuilding its own output with the same history changes nothing.
 */
object TrentaseiNotes {
    /** First line of the section owned by the game. */
    const val HEADER: String = "🎲 36 domande"

    /** Longest question text kept in an entry before it is cut with an ellipsis. */
    const val SHORT_QUESTION_MAX: Int = 60

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN)
    private val ENTRY = Regex("""^(\d{1,2})\. (.+)$""")
    private val DATED = Regex("""^(.*?) \((\d{1,2} \p{L}+ \d{4})\): (.*)$""")
    private val LEGACY_HEADER = Regex("""^36 domande, (.+):$""")
    private val LINE_BREAKS = Regex("""\s*\R\s*""")
    private val LEADING_BLANK_LINES = Regex("""^(?:[ \t]*\R)+""")
    private const val ANSWER_SEPARATOR = ": "

    /** One question of the section. [order] keeps the position in the notes for ties. */
    private data class Entry(
        val number: Int,
        val question: String,
        val answer: String,
        val date: LocalDate?,
        val order: Int = 0,
    ) {
        fun line(): String =
            buildString {
                append(number).append(". ").append(question)
                date?.let { append(" (").append(it.format(DATE)).append(')') }
                if (answer.isNotEmpty()) append(ANSWER_SEPARATOR).append(answer)
            }
    }

    /** A block of the game found in the notes: where it was and the entries it held. */
    private class Parsed(
        val chunks: List<List<String>>,
        val entries: List<Entry>,
        val foundBlock: Boolean,
    )

    /**
     * [notes] with the 36 questions section rebuilt from [history], the person's whole game history.
     *
     * @param questionNumbers the question number of each card id of the 36 questions deck; answers to
     * cards missing from it are left out.
     * @param zone the time zone that turns an answer's `at` into the day written next to it.
     */
    fun rebuild(
        notes: String,
        history: List<GameAnswer>,
        questionNumbers: Map<String, Int>,
        zone: ZoneId,
    ): String {
        val parsed = parse(notes)
        val fromNotes =
            parsed.entries
                .groupBy { it.number }
                .mapValues { (_, list) -> list.maxWith(compareBy<Entry, LocalDate?>(nullsFirst()) { it.date }.thenBy { it.order }) }
        val entries = (fromNotes + fromHistory(history, questionNumbers, zone)).values.sortedBy { it.number }
        val section = if (entries.isEmpty()) null else (listOf(HEADER) + entries.map { it.line() }).joinToString("\n")

        if (!parsed.foundBlock) {
            return when {
                section == null -> notes
                notes.isBlank() -> section
                else -> notes.trimEnd() + "\n\n" + section
            }
        }
        // chunks[0] is the text before the first block, every later chunk follows a block.
        val last = parsed.chunks.lastIndex
        val pieces = mutableListOf<String>()
        parsed.chunks.forEachIndexed { index, lines ->
            var text = lines.joinToString("\n")
            if (index > 0) text = text.replace(LEADING_BLANK_LINES, "")
            if (index < last) text = text.trimEnd()
            if (index == 1 && section != null) pieces += section
            if (text.isNotBlank()) pieces += text
        }
        return pieces.joinToString("\n\n")
    }

    /** The question cut to [SHORT_QUESTION_MAX] characters, on a word boundary when possible. */
    fun shortQuestion(text: String): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= SHORT_QUESTION_MAX) return clean
        val cut = clean.take(SHORT_QUESTION_MAX)
        val space = cut.lastIndexOf(' ')
        val head = if (space > SHORT_QUESTION_MAX / 2) cut.take(space) else cut
        return head.trimEnd(',', ';', ':', '.', ' ') + "…"
    }

    private fun fromHistory(
        history: List<GameAnswer>,
        questionNumbers: Map<String, Int>,
        zone: ZoneId,
    ): Map<Int, Entry> =
        history
            .asSequence()
            .filter { it.game == GameType.TRENTASEI && !it.real.isNullOrBlank() }
            .mapNotNull { answer -> questionNumbers[answer.itemId]?.let { it to answer } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (number, answers) ->
                val latest = answers.maxBy { it.at }
                Entry(
                    number = number,
                    question = shortQuestion(latest.prompt),
                    answer = oneLine(latest.real.orEmpty()),
                    date = Instant.ofEpochMilli(latest.at).atZone(zone).toLocalDate(),
                )
            }

    /** Splits [notes] into the user's text around the game's blocks, collecting the blocks' entries. */
    private fun parse(notes: String): Parsed {
        val lines = notes.lines()
        val chunks = mutableListOf(mutableListOf<String>())
        val entries = mutableListOf<Entry>()
        var foundBlock = false
        var i = 0
        while (i < lines.size) {
            val header = lines[i].trim()
            val legacy = LEGACY_HEADER.matchEntire(header)
            val blockEnd = entryRunEnd(lines, i + 1)
            // An old header without entries is the user's own text; ours is dropped even when empty.
            if (header == HEADER || (legacy != null && blockEnd > i + 1)) {
                val legacyDate = legacy?.let { parseDate(it.groupValues[1]) }
                for (j in i + 1 until blockEnd) {
                    val match = ENTRY.matchEntire(lines[j].trim()) ?: continue
                    entries += entryOf(match, legacy != null, legacyDate, entries.size)
                }
                foundBlock = true
                chunks += mutableListOf<String>()
                i = blockEnd
            } else {
                chunks.last() += lines[i]
                i++
            }
        }
        return Parsed(chunks, entries, foundBlock)
    }

    /** The index after the run of entry lines starting at [from]. */
    private fun entryRunEnd(
        lines: List<String>,
        from: Int,
    ): Int {
        var end = from
        while (end < lines.size && ENTRY.matches(lines[end].trim())) end++
        return end
    }

    private fun entryOf(
        match: MatchResult,
        legacy: Boolean,
        legacyDate: LocalDate?,
        order: Int,
    ): Entry {
        val number = match.groupValues[1].toInt()
        val body = match.groupValues[2]
        val dated = if (legacy) null else DATED.matchEntire(body)
        if (dated != null) {
            val date = parseDate(dated.groupValues[2])
            if (date != null) return Entry(number, dated.groupValues[1], dated.groupValues[3].trim(), date, order)
        }
        val split = body.indexOf(ANSWER_SEPARATOR)
        return if (split < 0) {
            Entry(number, body.trim(), "", legacyDate, order)
        } else {
            Entry(number, body.substring(0, split).trim(), body.substring(split + ANSWER_SEPARATOR.length).trim(), legacyDate, order)
        }
    }

    private fun parseDate(text: String): LocalDate? = runCatching { LocalDate.parse(text.trim(), DATE) }.getOrNull()

    private fun oneLine(text: String): String = text.trim().replace(LINE_BREAKS, " ")
}
