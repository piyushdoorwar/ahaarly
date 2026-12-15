package com.piyushdoorwar.ahaarly.core.telemetry

import java.time.LocalDate
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

/** OB-L4: UTC consent-epoch age, no exact installation date on the wire. */
internal data class RetentionAge(val bucket: String, val week: String, val exactDay: String) {
    companion object {
        fun from(first: Long, today: Long): RetentionAge? {
            if (first < 0 || today < first || today > LocalDate.of(9999, 12, 31).toEpochDay()) return null
            val age = today - first
            val bucket = when (age) {
                0L -> "0"
                1L -> "1"
                in 2L..6L -> "2-6"
                in 7L..13L -> "7-13"
                in 14L..29L -> "14-29"
                else -> "30+"
            }
            val week = LocalDate.ofEpochDay(first).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
            return RetentionAge(bucket, week, if (age in setOf(1L, 7L, 30L)) age.toString() else "")
        }

        fun valid(bucket: String, week: String, exactDay: String): Boolean {
            if (!Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(week)) return false
            val date = runCatching { LocalDate.parse(week) }.getOrNull() ?: return false
            if (date.year !in 1969..9999 || date.dayOfWeek != DayOfWeek.MONDAY) return false
            return when (bucket) {
                "0", "2-6", "14-29" -> exactDay == ""
                "1" -> exactDay == "1"
                "7-13" -> exactDay in setOf("", "7")
                "30+" -> exactDay in setOf("", "30")
                else -> false
            }
        }
    }
}
