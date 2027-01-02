package com.piyushdoorwar.ahaarly.ui.dashboard

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrinkEditorIssueTest {
    private val now = Instant.parse("2026-03-10T12:00:00Z")
    private val day = LocalDate.parse("2026-03-10")
    private val earlier = OffsetDateTime.of(2026, 3, 10, 9, 0, 0, 0, ZoneOffset.UTC)

    private fun issue(
        bottle: Boolean = false, bottleMl: Double? = null, volume: Double? = 250.0,
        foodDay: LocalDate? = day, consumed: OffsetDateTime? = earlier,
    ) = drinkEditorIssue(bottle, bottleMl, volume, foodDay, consumed, now)

    @Test fun `LK-27 a valid drink has no blocker`() {
        assertNull(issue())
        assertNull(issue(bottle = true, bottleMl = 750.0, volume = 375.0))
        assertNull(issue(volume = 100_000.0))
    }

    @Test fun `LK-27 the first blocker is named in field order`() {
        assertEquals(DrinkEditorIssue.BOTTLE, issue(bottle = true, bottleMl = 0.0, volume = null, foodDay = null))
        listOf(null, 0.0, -1.0, 100_001.0, Double.POSITIVE_INFINITY).forEach {
            assertEquals(DrinkEditorIssue.AMOUNT, issue(volume = it, foodDay = null))
        }
        assertEquals(DrinkEditorIssue.DATE, issue(foodDay = null, consumed = null))
        assertEquals(DrinkEditorIssue.TIME, issue(consumed = null))
        assertEquals(DrinkEditorIssue.FUTURE, issue(consumed = earlier.plusHours(4)))
    }

    @Test fun `LK-27 drink editor reasons match the drink proposal wording`() {
        assertEquals("Enter an amount greater than 0 and at most 100,000 mL.", DrinkEditorIssue.AMOUNT.message)
        assertEquals("Choose a time that is not in the future.", DrinkEditorIssue.FUTURE.message)
        assertEquals("Enter a bottle capacity greater than 0 and at most 100,000 mL.", DrinkEditorIssue.BOTTLE.message)
    }

    @Test fun `NC-19 a drink with no time opened at 23 59 and saved at 00 01 keeps its date and that time`() {
        val opened = java.time.ZonedDateTime.parse("2026-03-09T23:59Z")
        val saved = java.time.ZonedDateTime.parse("2026-03-10T00:01Z")
        assertEquals(opened, drinkMoment(opened.toLocalDate(), null, opened, saved))
        assertEquals("a date I pick is now again", saved, drinkMoment(saved.toLocalDate(), null, opened, saved))
        assertEquals("2026-03-09T21:00Z", drinkMoment(opened.toLocalDate(), java.time.LocalTime.of(21, 0), opened, saved).toString())
    }

    @Test fun `NC-19 LK-99 before midnight no time is now, and another day still asks for one`() {
        val opened = java.time.ZonedDateTime.parse("2026-03-10T12:00Z")
        val saved = opened.plusMinutes(3)
        assertEquals(saved, drinkMoment(day, null, opened, saved))
        assertNull("DH-10", drinkMoment(day.minusDays(1), null, opened, saved))
        assertNull(drinkMoment(null, null, opened, saved))
    }
}
