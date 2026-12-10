package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.folded
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal fun chatHistoryDate(daily: LocalDate?, createdAt: Long, zone: ZoneId): LocalDate =
    daily ?: Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate()

private val leadingZeroes = Regex("""\b0+(?=\d)""")
private val fullNumericDate = Regex("""(\d{4} \d{1,2} \d{1,2}|\d{1,2} \d{1,2} \d{4})""")
private fun dateSearchKey(text: String): String = folded(text).replace(leadingZeroes, "")

internal class ChatSearchDates(locale: Locale) {
    private val displayed = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    private val named = listOf("d MMM uuuu", "d MMMM uuuu", "MMM d uuuu", "MMMM d uuuu")
        .map { DateTimeFormatter.ofPattern(it, locale) } +
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)

    fun label(date: LocalDate): String = date.format(displayed)

    fun matches(date: LocalDate, query: String, today: LocalDate): Boolean {
        val key = dateSearchKey(query)
        if (key.isEmpty()) return false
        if (key == "today") return date == today

        val numeric = listOf(dateSearchKey(date.toString()), "${date.dayOfMonth} ${date.monthValue} ${date.year}")
        if (fullNumericDate.matches(key)) return key in numeric

        // Allow the query to start at any visible date component as the user types.
        return (numeric + (named + displayed).map { dateSearchKey(date.format(it)) })
            .any { " $key" in " $it" }
    }
}
