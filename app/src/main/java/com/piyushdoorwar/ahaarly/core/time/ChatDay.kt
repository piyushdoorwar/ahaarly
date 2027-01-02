package com.piyushdoorwar.ahaarly.core.time

import java.time.LocalDate
import java.time.ZonedDateTime

/** NC-01, NC-06: each date has its own chat from 00:00, and the open chat decides the day of undated food. */
object ChatDay {
    private const val ID_PREFIX = "day:"

    /** The date of today's chat at this moment. */
    fun of(now: ZonedDateTime): LocalDate = DayBoundary.dayOf(now.toInstant(), now.zone)

    /** NC-06, NC-09: where food with no date of its own goes; a started chat has no day, and nothing goes after today. */
    fun foodDay(chat: LocalDate?, today: LocalDate): LocalDate = if (chat == null || chat > today) today else chat

    fun foodDay(chat: LocalDate?, now: ZonedDateTime): LocalDate = foodDay(chat, of(now))

    /** NC-14: the day the note names, when undated food would not go where the word "Today" suggests. */
    fun noteDay(chat: LocalDate?, today: LocalDate): LocalDate? = if (chat == null || chat == today) null else foodDay(chat, today)

    /**
     * NC-19: the moment that counts as now when something is filed on [day]. A picker or editor [opened] before
     * midnight and saved after it still files as if at the time it was opened. It is not the entry's own time:
     * on an earlier day that is the meal's usual time (DC-13, EntryTime).
     */
    fun filedAt(day: LocalDate, opened: ZonedDateTime, now: ZonedDateTime): ZonedDateTime =
        if (day == of(opened) && day != of(now)) opened else now

    fun id(day: LocalDate): String = ID_PREFIX + day

    /** The date of a day chat from its ID; null for a started chat. */
    fun ofId(id: String): LocalDate? = id.takeIf { it.startsWith(ID_PREFIX) }
        ?.let { runCatching { LocalDate.parse(it.removePrefix(ID_PREFIX)) }.getOrNull() }
}

/**
 * NC-04, QR-01: when the day turns while the app stays open, the open day chat gives way to the new one.
 * It waits while something is under way in it or I have used it since, and a chat I opened myself is left alone.
 */
class DefaultChatFollow {
    private var leaving: Long? = null

    /** [open] is the date of the open chat and [revision] changes each time a chat is opened. True while it should give way. */
    fun waits(previous: LocalDate, current: LocalDate, open: LocalDate?, revision: Long): Boolean {
        if (previous != current && open == previous) leaving = revision
        if (leaving != revision || open == current) leaving = null
        return leaving != null
    }

    /** [idle]: no reply, sheet, dictation or draft. [used]: sent or added to since midnight. [returned]: back from the background. */
    fun moves(revision: Long, idle: Boolean, used: Boolean, returned: Boolean = false): Boolean {
        if (leaving != revision || !idle || used && !returned) return false
        leaving = null
        return true
    }
}
