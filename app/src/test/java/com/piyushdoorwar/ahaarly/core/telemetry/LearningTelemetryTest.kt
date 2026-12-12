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

    @Test fun `RSI-03 matched review costs are consumed once and local keys never upload`() {
        val receipts = LearningReceiptStore(2)
        val generation = receipts.generation()
        val summary = LearningSummary(skill = "food_proposal", outcome = "proposal_ready",
            promptVersion = "2026-12-12.1", modelVersion = "mixed", knownCostMicros = 123,
            pricedCalls = 2, unknownCostCalls = 1, validationFailures = 1)
        val localKey = "invented-local-message-id"
        receipts.remember(localKey, summary, generation)
        val review = learningReviewSummary("confirmed", null, null, true, receipts.take(localKey))
        assertTrue(review.costMatched)
        assertEquals(123L, review.knownCostMicros)
        assertEquals(1, review.unknownCostCalls)
        assertTrue(review.syncPending)
        assertFalse(TelemetryScrubber.encodeEvent(TelemetryEvent("learning", "proposal_review", learning = review)).contains(localKey))
        val second = learningReviewSummary("confirmed", null, null, false, receipts.take(localKey))
        assertFalse(second.costMatched)
        assertEquals(0, second.pricedCalls)
        assertNull(summary.copy(costMatched = true).sanitized())
        assertNull(summary.copy(validationFailures = 33).sanitized())
    }

    @Test fun `RSI-02 opt out and bounded receipt eviction cannot revive old costs`() {
        val receipts = LearningReceiptStore(1)
        val summary = LearningSummary(skill = "food_proposal", outcome = "proposal_ready")
        val generation = receipts.generation()
        receipts.remember("old", summary, generation)
        receipts.remember("new", summary, generation)
        assertNull(receipts.take("old"))
        receipts.clear()
        assertNull(receipts.take("new"))
        receipts.remember("old-in-flight", summary, generation)
        assertNull(receipts.take("old-in-flight"))
        assertFalse(receipts.isCurrent(generation))
        receipts.remember("fresh", summary, receipts.generation())
        assertNotNull(receipts.take("fresh"))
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
