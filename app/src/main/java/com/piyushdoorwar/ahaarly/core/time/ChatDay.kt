package com.piyushdoorwar.ahaarly.core.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * DC-03a: only the default chat waits until 04:00. Before that, the chat that started the day before is
 * still the current one, while what is logged in it belongs to the new date ([DayBoundary]).
 */
object ChatDay {
    /** A constant, not a setting. */
    val START: LocalTime = LocalTime.of(4, 0)

    /** The date of the default chat that is current at this moment. */
    fun of(instant: Instant, zone: ZoneId): LocalDate {
        val local = instant.atZone(zone).toLocalDateTime()
        return if (local.toLocalTime() < START) local.toLocalDate().minusDays(1) else local.toLocalDate()
    }

    fun of(now: ZonedDateTime): LocalDate = of(now.toInstant(), now.zone)

    /** The food day a chat stands for now: today for the current chat, else the date it started on; null with no fixed day. */
    fun foodDay(chat: LocalDate?, current: LocalDate, today: LocalDate): LocalDate? = if (chat == current) today else chat

    /** Where food added to a chat with no date is filed (DC-13). */
    fun foodDay(chat: LocalDate?, now: ZonedDateTime): LocalDate {
        val today = DayBoundary.dayOf(now.toInstant(), now.zone)
        return foodDay(chat, of(now), today) ?: today
    }

    /** The default chat for a food day: today's food goes to the current chat, another day has its own. */
    fun chatFor(day: LocalDate, now: ZonedDateTime): LocalDate =
        if (day == DayBoundary.dayOf(now.toInstant(), now.zone)) of(now) else day
}

/**
 * DC-03a, QR-01: when the default chat changes while the app stays open, the open one gives way to the new one.
 * It waits until nothing is under way in it, and a chat I opened myself meanwhile is left alone.
 */
class DefaultChatFollow {
    private var leaving: Long? = null

    /** [open] is the date of the open chat and [revision] changes each time a chat is opened. */
    fun moves(previous: LocalDate, current: LocalDate, open: LocalDate?, revision: Long, idle: Boolean): Boolean {
        if (previous != current && open == previous) leaving = revision
        if (leaving != revision || open == current) leaving = null
        if (leaving == null || !idle) return false
        leaving = null
        return true
    }
}
