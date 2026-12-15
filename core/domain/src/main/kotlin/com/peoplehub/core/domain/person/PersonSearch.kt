package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.ReminderCompletion
import java.text.Normalizer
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

/** Searches a literal phrase in the profile and its linked records, including projected game facts. */
fun searchPerson(
    query: String,
    person: Person,
    history: List<CheckIn>,
    events: List<PersonEvent>,
    reminders: List<Reminder>,
    completions: Map<String, ReminderCompletion>,
    zone: ZoneId,
): List<PersonMatch> {
    val needle = fold(query.trim()).text
    if (needle.isBlank()) return emptyList()
    val results = mutableListOf<PersonMatch>()

    fun search(section: PersonSection, text: String?, id: String = person.id, title: String? = null, day: LocalDate? = null) {
        if (text.isNullOrBlank()) return
        excerpts(text, needle) { excerpt, ranges ->
            results += PersonMatch(section, excerpt, ranges, id, title, day)
        }
    }

    search(PersonSection.PROFILE, person.fullName)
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

private fun excerpts(source: String, needle: String, emit: (String, List<IntRange>) -> Unit) {
    val (text, offsets) = fold(source)
    var match = text.indexOf(needle, ignoreCase = true)
    while (match >= 0) {
        val first = offsets[match]
        val last = offsets[match + needle.length]
        val start = source.boundary(first - CONTEXT)
        val end = source.boundary(last + CONTEXT)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < source.length) "…" else ""
        val shift = prefix.length - start
        val ranges = mutableListOf<IntRange>()
        do {
            ranges += offsets[match] + shift until offsets[match + needle.length] + shift
            match = text.indexOf(needle, match + needle.length, ignoreCase = true)
        } while (match >= 0 && offsets[match + needle.length] <= end)
        emit(prefix + source.substring(start, end) + suffix, ranges)
    }
}

private fun String.boundary(index: Int): Int {
    val position = index.coerceIn(0, length)
    return if (position > 0 && getOrNull(position)?.isLowSurrogate() == true) position - 1 else position
}

private data class Folded(val text: String, val offsets: IntArray)

// Keep original offsets so that decomposed accents stay inside the highlighted range.
private fun fold(source: String): Folded {
    val offsets = IntArray(source.length + 1)
    val text = StringBuilder()
    source.forEachIndexed { index, char ->
        if (char.category != CharCategory.NON_SPACING_MARK) {
            offsets[text.length] = index
            text.append(char.withoutAccent())
        }
    }
    offsets[text.length] = source.length
    return Folded(text.toString(), offsets)
}

private fun Char.withoutAccent(): Char {
    if (code < 128 || isSurrogate()) return this
    val parts = Normalizer.normalize(toString(), Normalizer.Form.NFD)
    return if (parts.length > 1 && parts[1].category == CharCategory.NON_SPACING_MARK) parts.first() else this
}
