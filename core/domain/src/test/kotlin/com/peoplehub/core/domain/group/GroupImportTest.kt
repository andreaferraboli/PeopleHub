package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GroupImportTest {
    private val person = Person(id = "lorenzo", firstName = "Lorenzo", lastName = "Rossi", gender = Gender.MALE)
    private val host = GroupPlayer("host", "Andrea", 0, 1, emptyList())
    private val unlinked = GroupPlayer("p01", "Lollo", 0, 2, emptyList())
    private val deleted = GroupPlayer("p02", "Lollo", 0, 3, emptyList())
    private val linked = GroupPlayer("p03", "Lollo", 0, 4, emptyList())
    private val result = GroupResult(GameType.INDIZI, 100L, listOf(host, unlinked, deleted, linked))
    private val links =
        GroupLinks(
            personIds = mapOf("p02" to "removed", "p03" to person.id, "p04" to "absent"),
            genders = mapOf("p02" to Gender.FEMALE, "p03" to Gender.MALE),
        )

    @Test
    fun `save linked seats first even without votes and ask for guests with missing people`() {
        val live = setOf(person.id, "absent")
        assertEquals(listOf(linked, unlinked, deleted), GroupImport.pending(result, links, live))
        val partial = links.copy(saved = setOf("p03"), skipped = setOf("p01"))
        assertEquals(listOf(deleted), GroupImport.pending(result, partial, live))
        assertTrue(GroupImport.pending(result, GroupImport.skip(partial, deleted.pid), live).isEmpty())
    }

    @Test
    fun `a newly imported person becomes a linked guest for retries before save confirmation`() {
        val newPerson = person.copy(id = "new", gender = Gender.FEMALE)
        val updated = GroupImport.link(links, unlinked.pid, newPerson)
        assertEquals("new", updated.personIds[unlinked.pid])
        assertEquals(Gender.FEMALE, updated.genders[unlinked.pid])
        assertEquals(listOf(unlinked, linked, deleted), GroupImport.pending(result, updated, setOf("new", person.id)))
        assertTrue(updated.saved.isEmpty())
        assertEquals(updated, GroupImport.link(updated, unlinked.pid, newPerson))
        assertEquals(links, GroupImport.link(links, linked.pid, person))
    }

    @Test
    fun `replacing or skipping a deleted person clears stale private fields for that slot only`() {
        val replacement = person.copy(id = "replacement", gender = null)
        val updated = GroupImport.link(links, deleted.pid, replacement)
        assertEquals("replacement", updated.personIds[deleted.pid])
        assertEquals(mapOf(linked.pid to Gender.MALE), updated.genders)
        val skipped = GroupImport.skip(links, deleted.pid)
        assertEquals(links.personIds - deleted.pid, skipped.personIds)
        assertEquals(links.genders - deleted.pid, skipped.genders)
        assertEquals(setOf(deleted.pid), skipped.skipped)
    }

    @Test
    fun `refuses duplicate bindings and decisions on invalid or completed slots`() {
        assertThrows(IllegalArgumentException::class.java) { GroupImport.link(links, unlinked.pid, person) }
        assertThrows(IllegalArgumentException::class.java) { GroupImport.link(links, unlinked.pid, person.copy(id = "")) }
        val completed = GroupLinks(saved = setOf(linked.pid), skipped = setOf(deleted.pid))
        listOf("host", "p00", "p1", "p20", linked.pid, deleted.pid).forEach { pid ->
            assertThrows(IllegalArgumentException::class.java) { GroupImport.link(completed, pid, person) }
            assertThrows(IllegalArgumentException::class.java) { GroupImport.skip(completed, pid) }
        }
        val duplicate = links.copy(personIds = links.personIds + (unlinked.pid to person.id))
        assertThrows(IllegalArgumentException::class.java) { GroupImport.pending(result, duplicate, setOf(person.id)) }
    }

    @Test
    fun `linking an open-join guest releases an absent reservation for the same person`() {
        val absentPerson = Person(id = "absent", firstName = "Marco", lastName = "Bianchi", gender = Gender.MALE)
        val activeSeats = result.players.mapTo(mutableSetOf()) { it.pid }
        val updated = GroupImport.link(links, unlinked.pid, absentPerson, activeSeats)
        assertEquals("absent", updated.personIds[unlinked.pid])
        assertTrue("p04" !in updated.personIds)
        assertEquals(Gender.MALE, updated.genders[unlinked.pid])
        assertThrows(IllegalArgumentException::class.java) {
            GroupImport.link(links, unlinked.pid, person, activeSeats)
        }
    }

    @Test
    fun `invalid private checkpoints cannot make an occupied seat disappear on recovery`() {
        val broken =
            listOf(
                links.copy(saved = setOf("p01")),
                links.copy(saved = setOf("p04")),
                links.copy(skipped = setOf("host")),
                links.copy(skipped = setOf("p03"), saved = setOf("p03")),
                links.copy(personIds = links.personIds + ("host" to "andrea")),
                links.copy(genders = links.genders + ("p01" to Gender.FEMALE)),
            )
        broken.forEach { checkpoint ->
            assertThrows(IllegalArgumentException::class.java) { GroupImport.pending(result, checkpoint, setOf(person.id)) }
        }
    }
}
