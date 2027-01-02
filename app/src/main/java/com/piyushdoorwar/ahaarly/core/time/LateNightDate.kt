package com.piyushdoorwar.ahaarly.core.time

import java.time.LocalDate
import java.time.LocalTime

/**
 * DC-03b: food and drinks timed 00:00 to 03:59 were filed under the day before until days became calendar
 * days. Under the present rule no entry looks like that, so applying this again changes nothing.
 */
object LateNightDate {
    private const val DAY_MS = 86_400_000L
    /** When the old rule's day began. Kept for entries and backups made under it. */
    private val UNTIL_MS = LocalTime.of(4, 0).toSecondOfDay() * 1_000L

    /** The entry's own local date when the old rule filed it a day early, else null. Never throws on odd values. */
    fun corrected(date: String, atEpochMs: Long, offsetSeconds: Int): String? {
        val local = atEpochMs + offsetSeconds * 1_000L
        if (Math.floorMod(local, DAY_MS) >= UNTIL_MS) return null
        val own = LocalDate.ofEpochDay(Math.floorDiv(local, DAY_MS))
        return own.toString().takeIf { own.minusDays(1).toString() == date }
    }
}
