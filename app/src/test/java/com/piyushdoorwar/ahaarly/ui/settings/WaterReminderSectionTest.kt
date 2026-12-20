package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings
import com.piyushdoorwar.ahaarly.data.backup.BackupPreferences
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterReminderSectionTest {
    @Test fun `DH-28 a new install has the switch On with the default window`() {
        val settings = Settings(photoDays = 7)
        assertEquals(WaterReminderSettings(), settings.waterReminder)
        assertFalse(settings.waterReminderAsked)
    }

    @Test fun `DH-29 the end choices start an hour after the start`() {
        assertEquals("00:00", waterReminderStartOptions().first())
        assertEquals("22:00", waterReminderStartOptions().last())
        assertEquals("09:00", waterReminderEndOptions("08:00").first())
        assertEquals("23:00", waterReminderEndOptions("08:00").last())
    }

    @Test fun `DH-29 moving the start past the end keeps the window valid`() {
        val moved = withWaterReminderStart(WaterReminderSettings(), "22:00")
        assertEquals("23:00", moved.end)
        assertTrue(moved.valid())
        assertEquals("22:00", withWaterReminderStart(WaterReminderSettings(), "09:00").end)
    }

    @Test fun `DH-33 the backup carries the switch, window and interval, and older backups restore the defaults`() {
        val json = Json { ignoreUnknownKeys = true }
        val saved = BackupPreferences(waterReminder = WaterReminderSettings(on = false, start = "09:00", end = "21:00", intervalHours = 3))
        val text = json.encodeToString(BackupPreferences.serializer(), saved)
        assertTrue(text.contains("\"waterReminder\""))
        assertEquals(saved.waterReminder, json.decodeFromString(BackupPreferences.serializer(), text).waterReminder)
        assertNull(json.decodeFromString(BackupPreferences.serializer(), "{}").waterReminder)
    }

    @Test fun `DH-32 the best-effort line and the blocked line are plain`() {
        assertEquals("Notifications are blocked. Allow them in the phone's settings.", WATER_REMINDER_BLOCKED)
        assertFalse(WATER_REMINDER_BEST_EFFORT.any(Char::isDigit))
    }
}
