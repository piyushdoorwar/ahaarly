package com.piyushdoorwar.ahaarly.core.time

import com.piyushdoorwar.ahaarly.core.model.MealType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

object EntryTime {
    /** DC-13: a given time is the clock time on that date, so 01:00 is early that morning. */
    fun resolve(day: LocalDate, time: LocalTime?, meal: MealType, now: Instant, zone: ZoneId): ZonedDateTime {
        if (time != null) return day.atTime(time).atZone(zone)
        if (day == DayBoundary.dayOf(now, zone)) return now.atZone(zone)
        val default = when (meal) {
            MealType.BREAKFAST -> LocalTime.of(8, 30)
            MealType.LUNCH -> LocalTime.of(13, 30)
            MealType.SNACK -> LocalTime.of(17, 0)
            MealType.DINNER -> LocalTime.of(20, 30)
            MealType.UNKNOWN -> LocalTime.NOON
        }
        return day.atTime(default).atZone(zone)
    }
}
