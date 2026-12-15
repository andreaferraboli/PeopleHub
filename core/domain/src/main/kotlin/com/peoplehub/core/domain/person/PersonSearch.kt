package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.ReminderCompletion
import com.peoplehub.core.domain.util.normalizeSearchText
import com.peoplehub.core.domain.util.searchWords
import java.time.LocalDate
import java.time.ZoneId

/** Destination within a person's profile, independent of the order of its tabs. */
enum class PersonSection { PROFILE, NOTES, INTERESTS, OUTINGS, EVENTS, REMINDERS }

/** [highlights] index the original, accented UTF-16 text of [excerpt], as used by Compose. */
data class PersonMatch(
    val section: PersonSection,
    val excerpt: String,
    val highlights: List<IntRange>,
    val id: String,
    val title: String?,
    val day: LocalDate?,
)

/** Every query word must occur in the same entry, in any order, including its title when present. */
fun searchPerson(
    query: String,
    person: Person,
    history: List<CheckIn>,
    events: List<PersonEvent>,
    reminders: List<Reminder>,
    completions: Map<String, ReminderCompletion>,
    zone: ZoneId,
): List<PersonMatch> {
    val words = searchWords(query).distinct()
    if (words.isEmpty()) return emptyList()
    val results = mutableListOf<PersonMatch>()

    fun search(section: PersonSection, text: String?, id: String = person.id, title: String? = null, day: LocalDate? = null) {
        if (text.isNullOrBlank()) return
        val key = normalizeSearchText(text)
        val missing = words.filterNot { it in key }
        val includeTitle = missing.isNotEmpty()
        if (includeTitle && (title == null || missing.size == words.size)) return
        val source = if (includeTitle) "$title · $text" else text
        val normalized = if (includeTitle) normalizeSearchText(source) else key
        if (missing.any { it !in normalized }) return
        excerpts(source, normalized, words) { excerpt, ranges ->
            results += PersonMatch(section, excerpt, ranges, id, title.takeUnless { includeTitle }, day)
        }
    }

    person.tags.forEach { search(PersonSection.PROFILE, it) }
    search(PersonSection.NOTES, person.notes)
    person.interests.forEach {
        search(PersonSection.INTERESTS, it.key)
        search(PersonSection.INTERESTS, it.value, title = it.key)
    }
    history.filter { it.personId == person.id }.forEach {
        search(PersonSection.OUTINGS, it.note, it.id, day = it.timestamp.atZone(zone).toLocalDate())
    }
    events.filter { it.personId == person.id }.forEach {
        val day = it.dateTime.toLocalDate()
        search(PersonSection.EVENTS, it.title, it.id, day = day)
        search(PersonSection.EVENTS, it.description, it.id, it.title, day)
        search(PersonSection.EVENTS, it.category, it.id, it.title, day)
    }
    reminders.filter { it.personId == person.id }.forEach { reminder ->
        search(PersonSection.REMINDERS, reminder.title, reminder.id)
        search(PersonSection.REMINDERS, reminder.note, reminder.id, reminder.title)
        completions[reminder.id]?.history?.forEach {
            search(PersonSection.REMINDERS, it.note, reminder.id, reminder.title, it.day)
        }
    }
    return results
}

private const val CONTEXT = 42

private fun excerpts(source: String, key: String, words: List<String>, emit: (String, List<IntRange>) -> Unit) {
    val offsets = sourceOffsets(source, key.length)
    val matches = mutableListOf<IntRange>()
    for (word in words) {
        var index = key.indexOf(word)
        while (index >= 0) {
            val end = index + word.length
            matches += offsets[index] until offsets[end]
            index = key.indexOf(word, end)
        }
    }
    matches.sortBy { it.first }
    var index = 0
    while (index < matches.size) {
        val first = matches[index]
        val start = source.boundary(first.first - CONTEXT)
        val end = source.boundary(first.last + 1 + CONTEXT)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < source.length) "…" else ""
        val shift = prefix.length - start
        val ranges = mutableListOf<IntRange>()
        while (index < matches.size && matches[index].last < end) {
            val range = matches[index++]
            ranges += range.first + shift..range.last + shift
        }
        emit(prefix + source.substring(start, end) + suffix, ranges)
    }
}

private fun String.boundary(index: Int): Int {
    val position = index.coerceIn(0, length)
    return if (position > 0 && getOrNull(position)?.isLowSurrogate() == true) position - 1 else position
}

// Map the normalized UTF-16 indices back to the original, including any trailing combining marks.
private fun sourceOffsets(source: String, length: Int): IntArray {
    val offsets = IntArray(length + 1)
    var position = 0
    var index = 0
    while (index < source.length) {
        val next = index + Character.charCount(source.codePointAt(index))
        val units = if (source[index].code < 128) 1 else normalizeSearchText(source.substring(index, next)).length
        repeat(units) { offsets[position++] = index }
        index = next
    }
    offsets[length] = source.length
    return offsets
}
