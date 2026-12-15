package com.peoplehub.core.domain.person

import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.Interest
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.ReminderCompletion
import com.peoplehub.core.domain.model.ReminderDoneEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PersonSearchTest {
    private val day = LocalDate.of(2026, 2, 1)
    private val person =
        Person(
            id = "p",
            firstName = "Ada",
            lastName = "Verdi",
            tags = listOf("caffè"),
            notes = "Caffè freddo e caffe\u0300 FREDDO",
            interests = listOf(Interest("🎲 Cibo", "Caffè e tè")),
        )

    private fun search(query: String, profile: Person = person): List<PersonMatch> {
        val reminder = Reminder("r", "p", "Caffè", "caffè", targetIntervalDays = 1, jitterPercent = 0)
        val completion = ReminderCompletion("r", listOf(ReminderDoneEntry(day, null, note = "caffè")))
        val event = PersonEvent("e", "Caffè", day.atStartOfDay(), "Caffè", "Caffè", personId = "p")
        val outing = CheckIn("c", "p", Instant.parse("2026-01-31T23:30:00Z"), "caffè")
        return searchPerson(
            query,
            profile,
            listOf(outing, outing.copy(personId = "other")),
            listOf(event, event.copy(personId = "other")),
            listOf(reminder, reminder.copy(id = "s", personId = "other")),
            mapOf("r" to completion, "s" to completion.copy(reminderId = "s")),
            ZoneId.of("Europe/Rome"),
        )
    }

    @Test
    fun `words match in either order with original accents and offsets`() {
        val match = search("  CAFFÉ freddo ").single()
        assertEquals(PersonSection.NOTES, match.section)
        assertEquals(listOf("Caffè", "freddo", "caffe\u0300", "FREDDO"), match.highlights.map { match.excerpt.substring(it) })
        assertEquals(match, search("freddo caffè").single())
        assertEquals(match, search("freddo, caffè freddo").single())
    }

    @Test
    fun `words may be separated or split across a title and its text but all must match`() {
        val notes = person.copy(notes = "Un tè al bar vicino alla stazione")
        val match = search("staz TE", notes).single()
        assertEquals(listOf("tè", "staz"), match.highlights.map { match.excerpt.substring(it) })
        val interest = search("caffe cibo", notes).single()
        assertEquals(PersonSection.INTERESTS, interest.section)
        assertEquals(listOf("Cibo", "Caffè"), interest.highlights.map { interest.excerpt.substring(it) })
        assertTrue(search("cibo stazione", notes).isEmpty())
        assertTrue(search("tè assente", notes).isEmpty())
    }

    @Test
    fun `blank and missing searches have no matches`() {
        listOf("", "  ", ", - !", "\u0300", "never found").forEach { assertTrue(search(it).isEmpty()) }
    }

    @Test
    fun `all linked fields are searchable and other profiles stay out`() {
        val hits = search("caffe").groupBy { it.section }
        assertEquals(1, hits.getValue(PersonSection.PROFILE).size)
        assertTrue(search("ada verdi").isEmpty())
        assertTrue(search("Ada").isEmpty())
        assertTrue(search("Verdi").isEmpty())
        assertEquals(PersonSection.INTERESTS, search("cibo").single().section)
        assertEquals("🎲 Cibo", hits.getValue(PersonSection.INTERESTS).single().title)
        assertEquals(day, hits.getValue(PersonSection.OUTINGS).single().day)
        assertEquals(listOf("e", "e", "e"), hits.getValue(PersonSection.EVENTS).map { it.id })
        assertEquals(listOf("r", "r", "r"), hits.getValue(PersonSection.REMINDERS).map { it.id })
        assertEquals(day, hits.getValue(PersonSection.REMINDERS).last().day)
    }

    @Test
    fun `distant occurrences get separate bounded excerpts with valid Unicode`() {
        val padding = "🎲".repeat(80)
        val hits = search("tea", person.copy(notes = "${padding}Tea${padding}TEA$padding"))
        assertEquals(2, hits.size)
        hits.forEach {
            assertTrue(it.excerpt.startsWith("…") && it.excerpt.endsWith("…"))
            assertTrue(it.excerpt.length < 100)
            assertEquals(it.excerpt, it.excerpt.toByteArray().decodeToString())
            assertEquals("tea", it.excerpt.substring(it.highlights.single()).lowercase())
        }
    }
}
