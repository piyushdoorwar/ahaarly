package com.piyushdoorwar.ahaarly.core.telemetry

import org.junit.Assert.*
import org.junit.Test

class LearningTelemetryTest {
    @Test fun `RSI-03 pricing uses each provider call and preserves unknown costs`() {
        val execution = LearningExecution(0).apply {
            attempts = 3; retry = true
            recordCost("claude-haiku-5-5", 1000, 1000, 0, 0)
            recordCost("invented-model", 100, 100, 0, 0)
        }
        val summary = requireNotNull(execution.event("reply_ready", endNanos = 1_000_000).learning)
        assertEquals(600L, summary.knownCostMicros)
        assertEquals(1, summary.pricedCalls)
        assertEquals(2, summary.unknownCostCalls)
        assertTrue(summary.retry)
        assertEquals("mixed", summary.modelVersion)
    }

    @Test fun `RSI-01 one execution summarizes bounded attempts without content`() {
        val execution = LearningExecution(0L).apply {
            skill = "food_proposal"; attempts = 2; corrections = 1
            tier = "fast"; promptVersion = "2026-12-12.1"; input = 200
        }
        val event = requireNotNull(TelemetryScrubber.sanitizeEvent(execution.event("proposal_ready", endNanos = 100_000_000L)))
        assertEquals(1, event.count)
        assertEquals(100.0, event.durationMs, 0.0)
        assertEquals(2, event.learning?.attempts)
        assertEquals(1, event.learning?.corrections)
        assertEquals(200L, event.learning?.inputTokens)
    }

    @Test fun `RSI-02 rejects arbitrary categories and strips unrelated fields`() {
        val raw = TelemetryEvent("learning", "turn_execution", detail = "private example",
            model = "private example", count = 50, learning = LearningSummary(skill = "food_proposal"))
        val clean = requireNotNull(TelemetryScrubber.sanitizeEvent(raw))
        assertEquals(1, clean.count)
        assertFalse(TelemetryScrubber.encodeEvent(clean).contains("private example"))
        assertNull(TelemetryScrubber.sanitizeEvent(raw.copy(learning = LearningSummary(skill = "private example"))))
        assertNull(TelemetryScrubber.sanitizeEvent(raw.copy(learning = LearningSummary(attempts = 33))))
        assertNull(TelemetryScrubber.sanitizeEvent(raw.copy(learning = null)))
    }
}
