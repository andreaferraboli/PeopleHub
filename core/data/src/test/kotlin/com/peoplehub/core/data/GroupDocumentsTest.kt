package com.peoplehub.core.data

import com.google.firebase.Timestamp
import com.peoplehub.core.data.group.claims
import com.peoplehub.core.data.group.fields
import com.peoplehub.core.data.group.publicFields
import com.peoplehub.core.data.group.reservations
import com.peoplehub.core.domain.group.GroupGuest
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.model.Gender
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GroupDocumentsTest {
    private val setup =
        GroupSetup(
            guests =
                listOf(
                    GroupGuest("Ada", "person-1", Gender.FEMALE),
                    GroupGuest("Lollo"),
                    GroupGuest("Ada", "person-3"),
                ),
        )

    @Test
    fun `public root is independent of every guest and private attribute`() {
        val expiry = Timestamp(86_400L, 0)
        val fields = setup.publicFields("owner", "AB23XY", expiry)
        assertEquals(setup.copy(guests = emptyList()).publicFields("owner", "AB23XY", expiry), fields)
        assertEquals("lobby", fields["phase"])
        assertEquals(false, fields["spicy"])
        assertEquals(false, fields["spicyOnly"])
        assertEquals(true, fields["openJoin"])
    }

    @Test
    fun `spicy only is written only together with spicy`() {
        val expiry = Timestamp(86_400L, 0)
        assertEquals(true, setup.copy(spicy = true, spicyOnly = true).publicFields("owner", "AB23XY", expiry)["spicyOnly"])
        assertEquals(false, setup.copy(spicyOnly = true).publicFields("owner", "AB23XY", expiry)["spicyOnly"])
    }

    @Test
    fun `rematch claims follow each carried guest to its new seat and stay out of the public root`() {
        val rematch = setup.copy(guests = listOf(GroupGuest("Ada", uid = "anon-1"), GroupGuest("Lollo"), GroupGuest("Bea", uid = "anon-3")))
        assertEquals(mapOf("anon-1" to "p01", "anon-3" to "p03"), rematch.claims())
        assertEquals(emptyMap<String, String>(), setup.claims())
        val expiry = Timestamp(86_400L, 0)
        assertEquals(setup.publicFields("owner", "AB23XY", expiry), rematch.publicFields("owner", "AB23XY", expiry))
    }

    @Test
    fun `private reservations retain assigned seats across unlinked guests and namesakes`() {
        val fields = setup.reservations().fields()
        assertEquals(mapOf("p01" to "person-1", "p03" to "person-3"), fields["personIds"])
        assertEquals(mapOf("p01" to "female"), fields["genders"])
        assertEquals(emptyList<String>(), fields["skipped"])
        assertEquals(emptyList<String>(), fields["saved"])
    }
}
