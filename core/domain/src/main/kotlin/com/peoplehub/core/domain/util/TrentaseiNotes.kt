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
 * - The section starts at a line equal to [HEADER] and runs over the following lines written in the
 *   game's dated format (`"<number>. <text> (<d MMMM yyyy>)"`, optionally followed by `": <answer>"`).
 *   The first other line (blank or not, also a `"<number>. …"` line without the date) ends it and is the
 *   user's text. Everything outside the section is never changed, except for the blank lines around a
 *   removed block; text written right below the section stays right below it.
 * - The section is managed by the game: one line per question, in question order, with the **latest**
 *   non-blank answer of the history (highest `at`) and its local day. Playing a question again replaces
 *   its line, it never adds one, and a dated line edited by hand is rewritten from the latest registered
 *   answer whenever the history has that question. An activity done without a note says nothing, so it
 *   keeps the line it had. Line breaks inside an answer become spaces, so an entry is always one line.
 * - Questions without an answer in the history but with a line in the notes (the section itself, or
 *   a block of the previous version) keep that line, the most recent one by date: text in the notes
 *   is never lost, even when the history behind it is gone (an imported backup does not carry it).
 * - **Migration**: the previous version appended one dated block per match (`"36 domande, <date>:"`
 *   followed by `"<number>. <short question>: <answer>"` lines). Every such block with a valid date and
 *   at least one entry is absorbed into the section, which takes the place of the first block found;
 *   one with a date that does not parse was not written by the game and stays as text. An old line is
 *   split into question and answer only when it holds exactly one `": "`, the separator the game wrote;
 *   otherwise the question or the answer contained one too, so the line keeps its whole text as it was,
 *   followed by the block's date (`"<number>. <text as written> (<date>)"`). A continuation line of a
 *   multi-line answer in those blocks is not an entry, so it ends the block and stays in the notes as
 *   text.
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
    private val LEGACY_ENTRY = Regex("""^(\d{1,2})\. (.+)$""")
    private val SECTION_ENTRY = Regex("""^(\d{1,2})\. (.*?) \((\d{1,2} \p{L}+ \d{4})\)(?:: (.*))?$""")
    private val LEGACY_HEADER = Regex("""^36 domande, (.+):$""")
    private val LINE_BREAKS = Regex("""\s*\R\s*""")
    private val LEADING_BLANK_LINES = Regex("""^(?:[ \t]*\R)+""")
    private const val ANSWER_SEPARATOR = ": "
    private const val PARAGRAPH = "\n\n"

    /** One question of the section. [order] keeps the position in the notes for ties. */
    private data class Entry(
        val number: Int,
        val question: String,
        val answer: String,
        val date: LocalDate,
        val order: Int = 0,
    ) {
        fun line(): String =
            buildString {
                append(number).append(". ").append(question)
                append(" (").append(date.format(DATE)).append(')')
                if (answer.isNotEmpty()) append(ANSWER_SEPARATOR).append(answer)
            }
    }

    /**
     * The blocks of the game found in the notes: the user's text around them, the entries they held,
     * and whether the first block was the game's section (not an old block).
     */
    private class Parsed(
        val chunks: List<List<String>>,
        val entries: List<Entry>,
        val sectionFirst: Boolean,
    ) {
        val foundBlock: Boolean get() = chunks.size > 1
    }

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
                .mapValues { (_, list) -> list.maxWith(compareBy<Entry> { it.date }.thenBy { it.order }) }
        val entries = (fromNotes + fromHistory(history, questionNumbers, zone)).values.sortedBy { it.number }
        val section = if (entries.isEmpty()) null else (listOf(HEADER) + entries.map { it.line() }).joinToString("\n")

        if (!parsed.foundBlock) {
            return when {
                section == null -> notes
                notes.isBlank() -> section
                else -> notes.trimEnd() + PARAGRAPH + section
            }
        }
        // chunks[0] is the text before the first block, every later chunk follows a block.
        val last = parsed.chunks.lastIndex
        val out = StringBuilder()
        parsed.chunks.forEachIndexed { index, lines ->
            // Text written right below the game's section stays right below it.
            val glued = index == 1 && section != null && parsed.sectionFirst && lines.firstOrNull()?.isNotBlank() == true
            var text = lines.joinToString("\n")
            if (index > 0) text = text.replace(LEADING_BLANK_LINES, "")
            if (index < last) text = text.trimEnd()
            if (index == 1 && section != null) out.appendPiece(section, PARAGRAPH)
            if (text.isNotBlank()) out.appendPiece(text, if (glued) "\n" else PARAGRAPH)
        }
        return out.toString()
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

    private fun StringBuilder.appendPiece(
        text: String,
        separator: String,
    ) {
        if (isNotEmpty()) append(separator)
        append(text)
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
        var sectionFirst = false
        var i = 0
        while (i < lines.size) {
            val header = lines[i].trim()
            val legacyDate = LEGACY_HEADER.matchEntire(header)?.let { parseDate(it.groupValues[1]) }
            val block =
                when {
                    header == HEADER -> entryRun(lines, i + 1, ::sectionEntry)
                    legacyDate != null -> entryRun(lines, i + 1) { legacyEntry(it, legacyDate) }
                    else -> null
                }
            // An old header without entries is the user's own text; ours is dropped even when empty.
            if (block != null && (header == HEADER || block.isNotEmpty())) {
                if (chunks.size == 1) sectionFirst = header == HEADER
                block.forEach { entries += it.copy(order = entries.size) }
                chunks += mutableListOf<String>()
                i += 1 + block.size
            } else {
                chunks.last() += lines[i]
                i++
            }
        }
        return Parsed(chunks, entries, sectionFirst)
    }

    /** The entries on the lines from [from] on, up to the first line that [entryOf] does not accept. */
    private fun entryRun(
        lines: List<String>,
        from: Int,
        entryOf: (String) -> Entry?,
    ): List<Entry> =
        lines
            .asSequence()
            .drop(from)
            .map { entryOf(it.trim()) }
            .takeWhile { it != null }
            .filterNotNull()
            .toList()

    /** A line of the game's section, only in its dated format. */
    private fun sectionEntry(line: String): Entry? {
        val match = SECTION_ENTRY.matchEntire(line) ?: return null
        val date = parseDate(match.groupValues[3]) ?: return null
        return Entry(match.groupValues[1].toInt(), match.groupValues[2], match.groupValues[4], date)
    }

    /**
     * A line of an old block, `"<number>. <question>: <answer>"`. It is split only on a lone separator:
     * with more than one, the question or the answer held one too, so the whole text is kept as it is.
     */
    private fun legacyEntry(
        line: String,
        date: LocalDate,
    ): Entry? {
        val match = LEGACY_ENTRY.matchEntire(line) ?: return null
        val number = match.groupValues[1].toInt()
        val body = match.groupValues[2]
        val parts = body.split(ANSWER_SEPARATOR)
        return if (parts.size == 2 && parts.all { it.isNotBlank() }) {
            Entry(number, parts[0], parts[1], date)
        } else {
            Entry(number, body, "", date)
        }
    }

    private fun parseDate(text: String): LocalDate? = runCatching { LocalDate.parse(text.trim(), DATE) }.getOrNull()

    private fun oneLine(text: String): String = text.trim().replace(LINE_BREAKS, " ")
}
