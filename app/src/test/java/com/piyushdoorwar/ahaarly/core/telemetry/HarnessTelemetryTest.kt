package com.piyushdoorwar.ahaarly.core.telemetry

import org.junit.Assert.*
import org.junit.Test

class HarnessTelemetryTest {
    private val valid = HarnessTelemetrySummary("food_log", 1, 1, "optimized", "claude-sonnet-5",
        2, 1, 1, 1, 1, 0, 0, 0, 1, 0,
        2, 300, 123, 100, true, 0, 0)

    @Test fun rsi21RejectsUnknownVersionsCategoriesAndImpossibleCounts() {
        assertNotNull(valid.sanitized())
        listOf(valid.copy(skill = "private-food"), valid.copy(graphVersion = 2),
            valid.copy(skillVersion = 2), valid.copy(mode = "synthetic"), valid.copy(modelVersion = "private-model"),
            valid.copy(skipped = 2), valid.copy(executed = 3), valid.copy(mode = "baseline"),
            valid.copy(guardContext = 32), valid.copy(providerCalls = 0),
            valid.copy(totalTokens = -1), valid.copy(latencyMs = 3_600_001)).forEach {
            assertNull(it.sanitized())
        }
    }

    @Test fun rsi21OnlyAnonymousTypedSummarySurvivesAndUnknownRemainsUnknown() {
        val summary = valid.copy(providerCalls = null, totalTokens = null, costMicros = null,
            latencyMs = null, successful = null, corrections = null, duplicates = null)
        val event = TelemetryEvent("learning", "harness_execution", screen = "private",
            detail = "private", model = "private", count = 99, durationMs = 33.0,
            learning = LearningSummary(), harness = summary)
        val safe = requireNotNull(TelemetryScrubber.sanitizeEvent(event))
        assertEquals(1, safe.count)
        assertEquals(0.0, safe.durationMs, 0.0)
        assertNull(safe.learning)
        assertEquals(summary, safe.harness)
        assertNull(safe.harness?.costMicros)
        assertFalse(TelemetryScrubber.encodeEvent(safe).contains("private"))
        assertNull(TelemetryScrubber.sanitizeEvent(event.copy(harness = null)))
        assertNull(TelemetryScrubber.sanitizeEvent(event.copy(name = "turn_execution", learning = null)))
    }
}
