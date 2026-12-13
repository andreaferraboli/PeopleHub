package com.peoplehub.core.data

import com.google.firebase.Timestamp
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
        assertEquals(true, fields["openJoin"])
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
