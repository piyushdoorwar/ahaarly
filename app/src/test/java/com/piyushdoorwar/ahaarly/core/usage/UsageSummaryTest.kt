package com.piyushdoorwar.ahaarly.core.usage

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageSummaryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 6)
    private fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun call(at: Long, purpose: String = "chat") = UsageCall(at, purpose, "model", 10, 5, 3, 2)

    @Test fun `UL-02 period totals and buckets follow the food day`() {
        val calls = listOf(
            call(at(6, 9)), call(at(6, 2), "title"), // 02:00 on the 6th still belongs to the 5th
            call(at(4, 13)), call(at(1, 12)),
            call(at(1, 12) - 11L * 86_400_000), // 20 Nov, outside the week
        )
        val week = UsageSummary(calls, UsagePeriod.WEEK, today, zone)
        assertEquals(4, week.calls.size)
        assertEquals(7, week.buckets.size)
        // 30 Nov .. 6 Dec
        assertEquals(listOf(0L, 20L, 0L, 0L, 20L, 20L, 20L), week.buckets.map { it.tokens })
        assertEquals(UsageMix(40, 20, 12, 8), week.mix)
        assertEquals(listOf("chat" to 3, "title" to 1), week.byPurpose.map { it.purpose to it.calls })

        val day = UsageSummary(calls, UsagePeriod.TODAY, today, zone)
        assertEquals(1, day.calls.size)
        assertEquals(24, day.buckets.size)
        assertEquals(20L, day.buckets[5].tokens) // 09:00 is the sixth hour after 04:00
    }

    @Test fun `UL-07 period credit totals sum settled rows and keep pre-switch rows without credits`() {
        val calls = listOf(
            UsageCall(at(6, 9), "chat", "claude-haiku-5-5", 100, 50, 0, 0, id = 1, creditsMicro = 110_000L),
            UsageCall(at(5, 13), "chat", "claude-sonnet-5-5", 200, 100, 0, 0, id = 2, creditsMicro = 850_000L),
            UsageCall(at(4, 13), "chat", "claude-haiku-4-5", 300, 100, 0, 0, id = 3, creditsMicro = null),
        )
        val week = UsageSummary(calls, UsagePeriod.WEEK, today, zone)
        assertEquals(960_000L, week.creditsMicro)
        assertEquals(2, week.creditedCalls)
        assertEquals(1, week.uncreditedCalls)

        val preSwitchOnly = UsageSummary(listOf(calls[2]), UsagePeriod.WEEK, today, zone)
        assertEquals(0L, preSwitchOnly.creditsMicro)
        assertEquals(0, preSwitchOnly.creditedCalls)
        assertEquals(1, preSwitchOnly.uncreditedCalls)
    }

    @Test fun `UL-09 credits group into four plain features and fill the bars`() {
        fun paid(at: Long, purpose: String, micro: Long?) = UsageCall(at, purpose, "model", 10, 5, 3, 2, creditsMicro = micro)
        val week = UsageSummary(listOf(
            paid(at(6, 9), "chat", 300_000), paid(at(6, 10), "chat_label_image", 100_000),
            paid(at(5, 9), "my_food_label_text", 50_000), paid(at(5, 10), "barcode_web_search", 20_000),
            paid(at(4, 9), "title", 10_000), paid(at(4, 10), "chat", null),
        ), UsagePeriod.WEEK, today, zone)
        assertEquals(UsageFeature.entries.toList(), week.byFeature.map { it.feature })
        assertEquals(listOf(400_000L, 50_000L, 20_000L, 10_000L), week.byFeature.map { it.creditsMicro })
        assertEquals(listOf(3, 1, 1, 1), week.byFeature.map { it.calls })
        assertEquals(listOf(10_000L, 70_000L, 400_000L), week.buckets.takeLast(3).map { it.creditsMicro })
        assertEquals(UsageFeature.CHAT, UsageFeature.of("something_new"))
    }
}
