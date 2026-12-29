package com.piyushdoorwar.ahaarly.core.time

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** QR-01: food days and entry times come from the phone's clock, so a wrong one is worth a word. */
object ClockCheck {
    const val MESSAGE = "Check your phone's date and time. New entries use it."
    private val BEHIND: Duration = Duration.ofHours(24)

    /**
     * True when the phone's date is before [built], the day this version was built, or its time is more
     * than 24 hours behind [newestEntry]. A date ahead can't be told from a real one.
     */
    fun looksWrong(now: Instant, zone: ZoneId, built: LocalDate, newestEntry: Instant?): Boolean =
        now.atZone(zone).toLocalDate() < built || newestEntry != null && Duration.between(now, newestEntry) > BEHIND
}
