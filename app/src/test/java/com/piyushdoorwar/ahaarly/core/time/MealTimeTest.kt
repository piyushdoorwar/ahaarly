package com.piyushdoorwar.ahaarly.core.time

import com.piyushdoorwar.ahaarly.core.model.MealType
import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class MealTimeTest {
    private val today = LocalDate.parse("2026-12-10")
    private fun at(time: String) = ZonedDateTime.parse("2026-12-10T$time:00+05:30[Asia/Kolkata]")
    private fun meal(time: String) = MealTime.suggested(today, at(time))

    @Test fun `CF-26 each boundary minute gives the meal of its band`() {
        val expected = listOf("04:00" to MealType.BREAKFAST, "10:59" to MealType.BREAKFAST, "11:00" to MealType.LUNCH,
            "14:59" to MealType.LUNCH, "15:00" to MealType.SNACK, "17:59" to MealType.SNACK, "18:00" to MealType.DINNER,
            "23:59" to MealType.DINNER, "00:00" to MealType.DINNER, "03:59" to MealType.DINNER)
        assertEquals(expected, expected.map { (time, _) -> time to meal(time) })
    }

    @Test fun `CF-26 NC-06 at 2 at night it is dinner in today's chat and Other in yesterday's`() {
        val now = at("02:00")
        assertEquals(MealType.DINNER, MealTime.suggested(ChatDay.foodDay(today, now), now))
        assertEquals(MealType.UNKNOWN, MealTime.suggested(ChatDay.foodDay(today.minusDays(1), now), now))
    }

    @Test fun `CF-26 DC-13 an earlier day stays Other`() {
        assertEquals(MealType.UNKNOWN, MealTime.suggested(today.minusDays(1), at("13:00")))
        assertEquals("Other", MealType.UNKNOWN.label)
    }
}
