package com.peoplehub.core.data

import com.google.firebase.Timestamp
import com.peoplehub.core.data.group.fields
import com.peoplehub.core.data.group.privateTestFields
import com.peoplehub.core.data.group.publicFields
import com.peoplehub.core.data.group.reservations
import com.peoplehub.core.domain.group.GroupGuest
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.model.Gender
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
        assertFalse("spicyOnly" in fields)
        assertEquals(true, fields["openJoin"])
    }

    @Test
    fun `spicy only is written only when true, so rules without the field still accept the game`() {
        val expiry = Timestamp(86_400L, 0)
        assertEquals(true, setup.copy(spicy = true, spicyOnly = true).publicFields("owner", "AB23XY", expiry)["spicyOnly"])
        assertFalse("spicyOnly" in setup.copy(spicyOnly = true).publicFields("owner", "AB23XY", expiry))
        assertFalse("spicyOnly" in setup.copy(spicy = true).publicFields("owner", "AB23XY", expiry))
    }

    @Test
    fun `testBots and the private test marker are written only for a test game`() {
        val expiry = Timestamp(86_400L, 0)
        assertFalse("testBots" in setup.publicFields("owner", "AB23XY", expiry))
        assertEquals(emptyMap<String, Any>(), setup.privateTestFields())

        val test = GroupSetup(guests = GroupSetup.bots(3), testBots = 3)
        assertEquals(3, test.publicFields("owner", "AB23XY", expiry)["testBots"])
        assertEquals(mapOf("test" to true, "testBots" to 3), test.privateTestFields())
        assertEquals(listOf("p01", "p02", "p03"), test.seatIds())
        assertEquals(emptyMap<String, String>(), test.reservations().fields()["personIds"])
        assertEquals(
            setup.publicFields("owner", "AB23XY", expiry),
            test.publicFields("owner", "AB23XY", expiry) - "testBots",
        )
    }

    @Test
    fun `rematch guests keep their pinned seats, new guests fill the gaps and nothing reaches the public root`() {
        val rematch =
            setup.copy(
                guests =
                    listOf(
                        GroupGuest("Ada", "person-1", Gender.FEMALE, pid = "p04"),
                        GroupGuest("Lollo"),
                        GroupGuest("Bea", "person-3", pid = "p01"),
                    ),
            )
        assertEquals(listOf("p04", "p02", "p01"), rematch.seatIds())
        assertEquals(mapOf("p04" to "person-1", "p01" to "person-3"), rematch.reservations().fields()["personIds"])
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
