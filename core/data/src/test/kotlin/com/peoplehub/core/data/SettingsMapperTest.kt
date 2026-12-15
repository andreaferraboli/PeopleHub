package com.peoplehub.core.data

import com.peoplehub.core.data.mapping.SettingsMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.ZoneId

class SettingsMapperTest {
    @Test
    fun `calendar zone comes from settings with a safe Rome default`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals(tokyo, SettingsMapper.fromDoc(SettingsMapper.timeZoneDoc(tokyo.id)).timeZone)
        assertEquals(ZoneId.of("Europe/Rome"), SettingsMapper.fromDoc(null).timeZone)
        assertEquals(ZoneId.of("Europe/Rome"), SettingsMapper.fromDoc(mapOf("timeZone" to "invalid")).timeZone)
    }
}
