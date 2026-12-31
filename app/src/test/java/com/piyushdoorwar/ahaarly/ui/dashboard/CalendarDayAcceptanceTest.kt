package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.time.ChatDay
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.core.time.MealTime
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Black-box tests from the spec: DC-03, DC-03a, DH-05a, DH-20, CG-06 and CF-26. */
class CalendarDayAcceptanceTest {
    private val zones = listOf("Asia/Kolkata", "Europe/London", "America/New_York", "Africa/Cairo", "Asia/Kathmandu",
        "Pacific/Kiritimati", "Pacific/Pago_Pago", "Australia/Lord_Howe").map(ZoneId::of)
    private val year = generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }.take(366).toList()

    @Test fun `DC-03 days join with no gap or overlap in every zone, clock changes included`() {
        for (zone in zones) for (day in year) {
            val start = DayBoundary.startOf(day, zone).toInstant()
            val end = DayBoundary.endExclusive(day, zone).toInstant()
            assertEquals("$zone $day", DayBoundary.startOf(day.plusDays(1), zone).toInstant(), end)
            assertEquals("$zone $day", day, DayBoundary.dayOf(start, zone))
            assertEquals("$zone $day", day, DayBoundary.dayOf(end.minusMillis(1), zone))
        }
    }

    @Test fun `DC-03a the current chat changes only at 04 00 local, on any night of the year`() {
        for (zone in zones) for (day in year) {
            fun at(time: String) = LocalDateTime.of(day, LocalTime.parse(time)).atZone(zone)
            assertEquals("$zone $day 03:59", day.minusDays(1), ChatDay.of(at("03:59")))
            assertEquals("$zone $day 04:00", day, ChatDay.of(at("04:00")))
            assertEquals("$zone $day 23:59", day, ChatDay.of(at("23:59")))
            assertEquals("undated food at 03:59", day, ChatDay.foodDay(day.minusDays(1), at("03:59")))
        }
    }

    @Test fun `DC-03a the same moment is the current chat of one zone and an earlier chat of another`() {
        val moment = Instant.parse("2026-12-08T21:00:00Z") // 02:30 on the 9th in India, 16:00 on the 8th in New York.
        val eighth = LocalDate.of(2026, 12, 8)
        assertEquals(eighth, ChatDay.of(moment, ZoneId.of("Asia/Kolkata")))
        assertEquals(eighth.plusDays(1), ChatDay.foodDay(eighth, moment.atZone(ZoneId.of("Asia/Kolkata"))))
        assertEquals(eighth, ChatDay.foodDay(eighth, moment.atZone(ZoneId.of("America/New_York"))))
    }

    @Test fun `DH-05a a 00 00 to 23 59 record counts in full, today and on past days, in every zone`() = runBlocking {
        val days = (6L downTo 0L).map(LocalDate.of(2026, 10, 25)::minusDays) + (6L downTo 0L).map(LocalDate.of(2026, 3, 29)::minusDays)
        for (zone in zones) {
            val counts = readStepCounts(StepsRange(days.first(), zone), days) { start, end ->
                days.sumOf { day ->
                    val from = day.atStartOfDay(zone).toInstant()
                    val to = day.atTime(23, 59).atZone(zone).toInstant()
                    val inside = Duration.between(maxOf(start, from), minOf(end, to)).toMillis().coerceAtLeast(0)
                    8_000 * inside / Duration.between(from, to).toMillis()
                }
            }
            assertEquals("$zone", days.associateWith { 8_000L }, counts)
        }
    }

    @Test fun `DH-20 no data stays no data, and zero stays zero`() = runBlocking {
        val today = LocalDate.of(2026, 12, 11)
        val range = StepsRange(today, ZoneId.of("Asia/Kolkata"))
        assertEquals(mapOf<LocalDate, Long?>(today to null), readStepCounts(range, listOf(today)) { _, _ -> null })
        assertEquals(mapOf<LocalDate, Long?>(today to 0L), readStepCounts(range, listOf(today)) { _, _ -> 0L })
    }

    @Test fun `CG-06 DH-05a the goal reads seven whole completed days, never today`() {
        val today = LocalDate.of(2026, 3, 1)
        val dates = CalorieGoal.activityDates(today)
        assertEquals((7L downTo 1L).map(today::minusDays), dates.sorted())
        val (from, to) = DayBoundary.localBounds(dates.min()..dates.max())
        assertEquals(LocalDateTime.parse("2026-02-22T00:00") to LocalDateTime.parse("2026-03-01T00:00"), from to to)
    }

    @Test fun `CF-26 every minute of the day has the meal of its band`() {
        val day = LocalDate.of(2026, 12, 10)
        for (minute in 0 until 24 * 60) {
            val expected = when (minute / 60) {
                in 4..10 -> MealType.BREAKFAST
                in 11..14 -> MealType.LUNCH
                in 15..17 -> MealType.SNACK
                else -> MealType.DINNER
            }
            val now = day.atStartOfDay().plusMinutes(minute.toLong()).atZone(ZoneId.of("Asia/Kolkata"))
            assertEquals(now.toString(), expected, MealTime.suggested(day, now))
        }
    }
}
