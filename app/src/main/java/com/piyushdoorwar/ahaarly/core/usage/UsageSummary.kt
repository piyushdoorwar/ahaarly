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

data class UsageBucket(val start: Long, val tokens: Long, val creditsMicro: Long = 0)

/** UL-09: the four plain features Usage groups purposes into; label photos belong to where they came from. */
enum class UsageFeature(val label: String) {
    CHAT("Chat"), MY_FOODS("My Foods"), BARCODE("Barcode lookups"), TITLES("Chat titles");

    companion object {
        fun of(purpose: String): UsageFeature = when {
            purpose == "my_food" || purpose.startsWith("my_food_") -> MY_FOODS
            purpose == "barcode_web_search" -> BARCODE
            purpose == "chat_web_search" -> CHAT
            purpose == "title" -> TITLES
            else -> CHAT
        }
    }
}

data class FeatureCredits(val feature: UsageFeature, val calls: Int, val creditsMicro: Long)

data class UsageMix(val input: Long, val output: Long, val cacheWrite: Long, val cacheRead: Long) {
    val total: Long get() = input + output + cacheWrite + cacheRead
}

data class PurposeTotal(val purpose: String, val calls: Int, val tokens: Long)

/** UL-02: period totals and chart buckets on the food day, midnight to midnight. */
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
            val inHour = calls.filter { it.at in begin until end }
            UsageBucket(begin, inHour.sumOf { it.total }, inHour.sumOf { it.creditsMicro ?: 0L })
        }
    } else {
        (0 until period.days).map { offset ->
            val day = firstDay.plusDays(offset)
            val onDay = calls.filter { DayBoundary.dayOf(Instant.ofEpochMilli(it.at), zone) == day }
            UsageBucket(DayBoundary.startOf(day, zone).toInstant().toEpochMilli(),
                onDay.sumOf { it.total }, onDay.sumOf { it.creditsMicro ?: 0L })
        }
    }

    val byPurpose: List<PurposeTotal> = calls.groupBy { it.purpose }
        .map { (purpose, rows) -> PurposeTotal(purpose, rows.size, rows.sumOf { it.total }) }
        .sortedByDescending { it.tokens }

    /** UL-09: every feature in a fixed order, zero when unused, so colours and rows stay put. */
    val byFeature: List<FeatureCredits> = UsageFeature.entries.map { feature ->
        val rows = calls.filter { UsageFeature.of(it.purpose) == feature }
        FeatureCredits(feature, rows.size, rows.sumOf { it.creditsMicro ?: 0L })
    }

    fun dayOf(call: UsageCall): LocalDate = DayBoundary.dayOf(Instant.ofEpochMilli(call.at), zone)
}
