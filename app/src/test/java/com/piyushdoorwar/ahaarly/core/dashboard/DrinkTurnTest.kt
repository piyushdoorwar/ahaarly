package com.piyushdoorwar.ahaarly.core.dashboard

import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrinkTurnTest {
    private val day = LocalDate.parse("2026-12-22")

    @Test fun `DH-46 my message is the volume and drink, with a time only when it is not now`() {
        assertEquals("250 mL Water", DrinkTurn.text("Water", 250.0, null))
        assertEquals("250 mL Water at 14:00", DrinkTurn.text("Water", 250.0, LocalTime.of(14, 0)))
        val now = LocalTime.of(15, 7, 40)
        assertNull(DrinkTurn.chosenTime(null, day, day, now))
        assertNull(DrinkTurn.chosenTime(LocalTime.of(15, 7), day, day, now))
        assertEquals(LocalTime.of(14, 0), DrinkTurn.chosenTime(LocalTime.of(14, 0), day, day, now))
        assertEquals(LocalTime.of(15, 7), DrinkTurn.chosenTime(LocalTime.of(15, 7), day.minusDays(1), day, now))
        assertNull(DrinkTurn.chosenTime(LocalTime.of(15, 6), day, day, now, LocalTime.of(15, 6, 50)))
    }

    @Test fun `DH-46 the item line adds the date only for another food day`() {
        assertNull(DrinkTurn.otherDay("2026-12-22", day))
        assertEquals("Tue 15 Dec", DrinkTurn.otherDay("2026-12-15", day))
    }

    @Test fun `DH-48 the stored reply records the drink for a removed card`() {
        val content = JsonArray(listOf(buildJsonObject {
            put("type", "tool_use")
            put("id", DrinkTurn.TOOL_ID_PREFIX + "abc")
            put("input", DrinkTurn.input("Water", true, 250.0, "2026-12-22"))
        })).toString()
        assertEquals(DrinkTurnSnapshot("Water", 250.0, "2026-12-22"), DrinkTurn.snapshot(content))
        assertNull(DrinkTurn.snapshot("[]"))
        assertNull(DrinkTurn.snapshot(JsonArray(listOf(JsonPrimitive("x"))).toString()))
    }
}
