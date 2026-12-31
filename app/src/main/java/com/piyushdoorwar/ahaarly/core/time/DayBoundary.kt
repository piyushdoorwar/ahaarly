package com.piyushdoorwar.ahaarly.core.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * DC-03: a food day is the calendar day, local 00:00 to the next 00:00. The chat that is open late at
 * night is a different question, which [ChatDay] answers. Pure Kotlin, no Android imports.
 */
object DayBoundary {
    /** The day an instant belongs to, in the given zone. */
    fun dayOf(instant: Instant, zone: ZoneId): LocalDate = instant.atZone(zone).toLocalDate()

    /** First moment of a day, resolved in the zone (a clock change at midnight moves it forward). */
    fun startOf(day: LocalDate, zone: ZoneId): ZonedDateTime = day.atStartOfDay(zone)

    /** First moment of the next day; the day covers [startOf, endExclusive). */
    fun endExclusive(day: LocalDate, zone: ZoneId): ZonedDateTime = startOf(day.plusDays(1), zone)

    /** DH-05a: whole days in local clock time, so every day's bucket starts at 00:00 even across a clock change. */
    fun localBounds(days: ClosedRange<LocalDate>): Pair<LocalDateTime, LocalDateTime> =
        days.start.atStartOfDay() to days.endInclusive.plusDays(1).atStartOfDay()
}
