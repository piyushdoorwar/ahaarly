package com.piyushdoorwar.ahaarly.core.usage

import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One API call's token counts (UL-01) and settled credits (UL-07), independent of Room. */
data class UsageCall(
    val at: Long, val purpose: String, val model: String,
    val input: Long, val output: Long, val cacheWrite: Long, val cacheRead: Long,
    val id: Long = 0,
    val creditsMicro: Long? = null,
) {
    val total: Long get() = input + output + cacheWrite + cacheRead
}

enum class UsagePeriod(val label: String, val days: Long) { TODAY("Today", 1), WEEK("7 days", 7), MONTH("30 days", 30) }

data class UsageBucket(val start: Long, val tokens: Long)

data class UsageMix(val input: Long, val output: Long, val cacheWrite: Long, val cacheRead: Long) {
    val total: Long get() = input + output + cacheWrite + cacheRead
}

data class PurposeTotal(val purpose: String, val calls: Int, val tokens: Long)

/** UL-02: period totals and chart buckets on the 04:00 food-day boundary. */
class UsageSummary(all: List<UsageCall>, val period: UsagePeriod, today: LocalDate, private val zone: ZoneId) {
    private val firstDay = today.minusDays(period.days - 1)
    private val from = DayBoundary.startOf(firstDay, zone).toInstant().toEpochMilli()
    private val until = DayBoundary.endExclusive(today, zone).toInstant().toEpochMilli()
    val calls: List<UsageCall> = all.filter { it.at in from until until }.sortedByDescending { it.at }

    val mix: UsageMix = UsageMix(calls.sumOf { it.input }, calls.sumOf { it.output },
        calls.sumOf { it.cacheWrite }, calls.sumOf { it.cacheRead })

    /** UL-07, HA-72: total settled credits in this period; pre-hosted/unsettled rows have null creditsMicro. */
    val creditsMicro: Long = calls.sumOf { it.creditsMicro ?: 0L }
    val creditedCalls: Int = calls.count { it.creditsMicro != null }
    val uncreditedCalls: Int = calls.size - creditedCalls

    /** Per hour for Today, per food day otherwise, oldest first, empty buckets included. */
    val buckets: List<UsageBucket> = if (period == UsagePeriod.TODAY) {
        val start = DayBoundary.startOf(today, zone)
        (0 until 24).map { hour ->
            val begin = start.plusHours(hour.toLong()).toInstant().toEpochMilli()
            val end = start.plusHours(hour + 1L).toInstant().toEpochMilli()
            UsageBucket(begin, calls.filter { it.at in begin until end }.sumOf { it.total })
        }
    } else {
        (0 until period.days).map { offset ->
            val day = firstDay.plusDays(offset)
            UsageBucket(DayBoundary.startOf(day, zone).toInstant().toEpochMilli(),
                calls.filter { DayBoundary.dayOf(Instant.ofEpochMilli(it.at), zone) == day }.sumOf { it.total })
        }
    }

    val byPurpose: List<PurposeTotal> = calls.groupBy { it.purpose }
        .map { (purpose, rows) -> PurposeTotal(purpose, rows.size, rows.sumOf { it.total }) }
        .sortedByDescending { it.tokens }

    fun dayOf(call: UsageCall): LocalDate = DayBoundary.dayOf(Instant.ofEpochMilli(call.at), zone)
}
