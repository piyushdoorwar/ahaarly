package com.piyushdoorwar.ahaarly.core.dashboard

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterReminderPolicyTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val noon = ZonedDateTime.of(2026, 12, 21, 12, 0, 0, 0, zone)
    private fun input(now: ZonedDateTime = noon, settings: WaterReminderSettings = WaterReminderSettings()) = WaterReminderInput(
        now = now, settings = settings, permissionGranted = true, setupFinished = true,
        lastDrinkAt = null, lastPostedAt = null, postedDay = null, postedCount = 0,
        fluidsTodayMl = 0.0, fluidsTargetMl = null,
    )

    @Test fun `DH-28 DH-29 defaults are on, 08 00 to 22 00, every 2 hours`() {
        val defaults = WaterReminderSettings()
        assertTrue(defaults.on)
        assertEquals("08:00", defaults.start)
        assertEquals("22:00", defaults.end)
        assertEquals(2, defaults.intervalHours)
        assertTrue(defaults.valid())
    }

    @Test fun `DH-29 the window needs the start before the end and an hour between, interval 1 to 3`() {
        assertFalse(WaterReminderSettings(start = "22:00", end = "08:00").valid())
        assertFalse(WaterReminderSettings(start = "08:00", end = "08:30").valid())
        assertTrue(WaterReminderSettings(start = "08:00", end = "09:00").valid())
        assertFalse(WaterReminderSettings(intervalHours = 4).valid())
        assertFalse(WaterReminderSettings(start = "8am").valid())
        assertEquals(WaterReminderSettings(on = false), WaterReminderSettings(on = false, intervalHours = 9).orDefaults())
    }

    @Test fun `DH-30 due inside the window with nothing recent`() = assertTrue(WaterReminderPolicy.due(input()))

    @Test fun `DH-30 the switch, the permission and setup each stop it`() {
        assertFalse(WaterReminderPolicy.due(input(settings = WaterReminderSettings(on = false))))
        assertFalse(WaterReminderPolicy.due(input().copy(permissionGranted = false)))
        assertFalse(WaterReminderPolicy.due(input().copy(setupFinished = false)))
    }

    @Test fun `DH-29 DH-30 outside the window nothing is posted, on the phone clock`() {
        assertFalse(WaterReminderPolicy.due(input(now = noon.withHour(7).withMinute(59))))
        assertTrue(WaterReminderPolicy.due(input(now = noon.withHour(8))))
        assertTrue(WaterReminderPolicy.due(input(now = noon.withHour(21).withMinute(59))))
        assertFalse(WaterReminderPolicy.due(input(now = noon.withHour(22))))
        // 01:00 is inside the 04:00 food day before, but outside the window.
        assertFalse(WaterReminderPolicy.due(input(now = noon.withHour(1))))
    }

    @Test fun `DH-30 a drink within the last interval resets the wait`() {
        val now = noon.toInstant()
        assertFalse(WaterReminderPolicy.due(input().copy(lastDrinkAt = now - Duration.ofMinutes(119))))
        assertTrue(WaterReminderPolicy.due(input().copy(lastDrinkAt = now - Duration.ofHours(2))))
        val hourly = input(settings = WaterReminderSettings(intervalHours = 1))
        assertTrue(WaterReminderPolicy.due(hourly.copy(lastDrinkAt = now - Duration.ofMinutes(61))))
    }

    @Test fun `DH-30 the first reminder is one interval after the morning's last drink`() {
        val drink = noon.withHour(8).withMinute(30).toInstant()
        assertFalse(WaterReminderPolicy.due(input(now = noon.withHour(10).withMinute(29)).copy(lastDrinkAt = drink)))
        assertTrue(WaterReminderPolicy.due(input(now = noon.withHour(10).withMinute(30)).copy(lastDrinkAt = drink)))
    }

    @Test fun `DH-30 DH-32 no reminder within the last interval of the previous one, so an overdue check posts once`() {
        val now = noon.toInstant()
        val posted = input().copy(lastPostedAt = now - Duration.ofMinutes(15), postedDay = noon.toLocalDate(), postedCount = 1)
        assertFalse(WaterReminderPolicy.due(posted))
        // A check that runs hours late is due once; its post starts a new interval.
        val late = input().copy(lastPostedAt = now - Duration.ofHours(6), postedDay = noon.toLocalDate(), postedCount = 1)
        assertTrue(WaterReminderPolicy.due(late))
        assertFalse(WaterReminderPolicy.due(late.copy(lastPostedAt = now, postedCount = 2)))
    }

    @Test fun `DH-30 at most 6 a local calendar day`() {
        val today = input().copy(postedDay = noon.toLocalDate(), postedCount = 6)
        assertFalse(WaterReminderPolicy.due(today))
        assertTrue(WaterReminderPolicy.due(today.copy(postedDay = LocalDate.of(2026, 12, 20))))
    }

    @Test fun `DH-30 the fluids target met stops reminders for the day`() {
        assertFalse(WaterReminderPolicy.due(input().copy(fluidsTodayMl = 2000.0, fluidsTargetMl = 2000)))
        assertTrue(WaterReminderPolicy.due(input().copy(fluidsTodayMl = 1999.0, fluidsTargetMl = 2000)))
        assertTrue(WaterReminderPolicy.due(input().copy(fluidsTodayMl = 5000.0, fluidsTargetMl = null)))
    }

    @Test fun `DH-31 the notification text has no figures`() {
        val text = WaterReminderPolicy.TITLE + " " + WaterReminderPolicy.BODY
        assertFalse(text.any(Char::isDigit))
        assertEquals("Time for some water", WaterReminderPolicy.TITLE)
        assertEquals("Log a drink when you have had one.", WaterReminderPolicy.BODY)
    }
}
