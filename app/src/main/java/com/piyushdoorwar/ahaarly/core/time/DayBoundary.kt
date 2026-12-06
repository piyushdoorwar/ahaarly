package com.piyushdoorwar.ahaarly.core.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * DC-03: a day runs from 04:00 to 04:00 local time. Between 00:00 and 03:59 the day is
 * still the previous calendar date. Pure Kotlin, no Android imports.
 */
object DayBoundary {
    val CUTOFF: LocalTime = LocalTime.of(4, 0)

    /** The day an instant belongs to, in the given zone. */
    fun dayOf(instant: Instant, zone: ZoneId): LocalDate {
        val local = instant.atZone(zone).toLocalDateTime()
        return if (local.toLocalTime() < CUTOFF) local.toLocalDate().minusDays(1) else local.toLocalDate()
    }

    /** First moment of a day (its 04:00), resolved in the zone (DST gaps move forward). */
    fun startOf(day: LocalDate, zone: ZoneId): ZonedDateTime = day.atTime(CUTOFF).atZone(zone)

    /** First moment of the next day; the day covers [startOf, endExclusive). */
    fun endExclusive(day: LocalDate, zone: ZoneId): ZonedDateTime = startOf(day.plusDays(1), zone)
}
