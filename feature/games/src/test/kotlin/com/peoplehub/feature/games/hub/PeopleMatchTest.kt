package com.peoplehub.feature.games.hub

import com.peoplehub.core.domain.model.Person
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PeopleMatchTest {
    private val person = Person(firstName = "Nicolò", lastName = "Bianchi")

    @Test
    fun `blank query matches everyone`() {
        assertTrue(matches(person, "  "))
    }

    @Test
    fun `every word must appear, case and accent insensitive`() {
        assertTrue(matches(person, "nicolo"))
        assertTrue(matches(person, "BIAN nic"))
        assertFalse(matches(person, "nicolo rossi"))
    }
}
