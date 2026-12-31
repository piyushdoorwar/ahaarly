package com.piyushdoorwar.ahaarly.core.time

import com.piyushdoorwar.ahaarly.core.model.MealType
import java.time.LocalDate
import java.time.ZonedDateTime

/** EC-01, CF-26: the one idea of meal times, shared by the chat starters and the Select food card. */
object MealTime {
    /** The meal of a local clock hour. */
    fun at(hour: Int): MealType = when (hour) {
        in 4..10 -> MealType.BREAKFAST
        in 11..14 -> MealType.LUNCH
        in 15..17 -> MealType.SNACK
        else -> MealType.DINNER
    }

    /** CF-26: only today's food takes its meal from the clock; the time says nothing about another day's meal. */
    fun suggested(foodDay: LocalDate, now: ZonedDateTime): MealType =
        if (foodDay == DayBoundary.dayOf(now.toInstant(), now.zone)) at(now.hour) else MealType.UNKNOWN
}
