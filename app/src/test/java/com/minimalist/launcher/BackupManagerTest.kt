package com.minimalist.launcher

import com.minimalist.launcher.data.BackupManager
import com.minimalist.launcher.data.BackupPayload
import com.minimalist.launcher.data.LauncherPrefs
import com.minimalist.launcher.ui.isQuietHour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerTest {

    @Test
    fun `export parse roundtrip v2`() {
        val payload = BackupPayload(
            favorites = setOf("com.a", "com.b"),
            hidden = setOf("com.c"),
            locked = setOf("com.d"),
            customNames = mapOf("com.a" to "My App"),
            showIcons = true,
            colourfulIcons = true,
            bedtimeEnabled = true,
            bedtimeStart = 22,
            bedtimeEnd = 7,
            workEnabled = true,
            workStart = 9,
            workEnd = 17,
            workHide = setOf("com.e"),
            pinHash = "deadbeef",
            pinSalt = "cafebabe",
            suggestionsEnabled = true,
            widgetId = 42,
            clock24h = false,
            focusPresets = listOf(10, 20, 30),
            quoteHistory = listOf("q1", "q2")
        )
        val json = BackupManager.export(payload, includePin = true)
        val parsed = BackupManager.parse(json)!!
        assertEquals(payload.favorites, parsed.favorites)
        assertEquals(payload.hidden, parsed.hidden)
        assertEquals(payload.locked, parsed.locked)
        assertEquals(payload.customNames, parsed.customNames)
        assertEquals(payload.showIcons, parsed.showIcons)
        assertEquals(payload.colourfulIcons, parsed.colourfulIcons)
        assertEquals(payload.bedtimeEnabled, parsed.bedtimeEnabled)
        assertEquals(payload.bedtimeStart, parsed.bedtimeStart)
        assertEquals(payload.bedtimeEnd, parsed.bedtimeEnd)
        assertEquals(payload.workEnabled, parsed.workEnabled)
        assertEquals(payload.workStart, parsed.workStart)
        assertEquals(payload.workEnd, parsed.workEnd)
        assertEquals(payload.workHide, parsed.workHide)
        assertEquals("deadbeef", parsed.pinHash)
        assertEquals("cafebabe", parsed.pinSalt)
        assertEquals(payload.suggestionsEnabled, parsed.suggestionsEnabled)
        assertEquals(42, parsed.widgetId)
        assertEquals(false, parsed.clock24h)
        assertEquals(payload.focusPresets, parsed.focusPresets)
        assertEquals(payload.quoteHistory, parsed.quoteHistory)
    }

    @Test
    fun `export excludes pin by default`() {
        val payload = BackupPayload(pinHash = "secret", pinSalt = "salt")
        val json = BackupManager.export(payload)
        val parsed = BackupManager.parse(json)!!
        assertNull(parsed.pinHash)
        assertNull(parsed.pinSalt)
    }

    @Test
    fun `parses v1 backup with newline sets and object favorites`() {
        val json = """
            {"v":1,
             "favorites":{"com.a":true,"com.b":true},
             "hidden":"com.c\ncom.d",
             "locked":"com.e",
             "customNames":{"com.a":"Renamed"},
             "showIcons":true,
             "bedtimeEnabled":false,
             "bedtimeStart":23,"bedtimeEnd":6,
             "workEnabled":false,"workStart":9,"workEnd":17,
             "workHide":"com.f",
             "pinHash":"abc123"}
        """.trimIndent()
        val parsed = BackupManager.parse(json)!!
        assertEquals(setOf("com.a", "com.b"), parsed.favorites)
        assertEquals(setOf("com.c", "com.d"), parsed.hidden)
        assertEquals(setOf("com.e"), parsed.locked)
        assertEquals(setOf("com.f"), parsed.workHide)
        assertEquals(mapOf("com.a" to "Renamed"), parsed.customNames)
        assertEquals("abc123", parsed.pinHash)
    }

    @Test
    fun `rejects unknown versions`() {
        assertNull(BackupManager.parse("""{"v":99}"""))
        assertNull(BackupManager.parse("not json"))
        assertNull(BackupManager.parse(""))
    }

    @Test
    fun `defaults are applied on missing fields`() {
        val parsed = BackupManager.parse("""{"v":2}""")!!
        assertEquals(emptySet<String>(), parsed.favorites)
        assertEquals(23, parsed.bedtimeStart)
        assertEquals(-1, parsed.widgetId)
        assertEquals(listOf(5, 15, 25, 50), parsed.focusPresets)
    }
}

class QuietHoursTest {
    @Test
    fun `normal window`() {
        assertTrue(isQuietHour(10, 9, 17))
        assertFalse(isQuietHour(8, 9, 17))
        assertFalse(isQuietHour(17, 9, 17)) // end exclusive
    }

    @Test
    fun `overnight window`() {
        assertTrue(isQuietHour(23, 23, 6))
        assertTrue(isQuietHour(2, 23, 6))
        assertTrue(isQuietHour(5, 23, 6))
        assertFalse(isQuietHour(6, 23, 6))
        assertFalse(isQuietHour(12, 23, 6))
    }

    @Test
    fun `equal start end disables`() {
        assertFalse(isQuietHour(5, 5, 5))
    }
}
