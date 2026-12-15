package com.piyushdoorwar.ahaarly.core.telemetry

import org.junit.Assert.*
import org.junit.Test

class LearningTelemetryTest {
    @Test fun `OB-L2 final My Foods review edit is coarse and does not duplicate receipt cost`() {
        val draft = com.piyushdoorwar.ahaarly.core.model.MyFood(name = "Synthetic", portion = 100.0,
            unit = "g", nutrients = mapOf("kcal" to 100.0))
        assertNull(myFoodReviewEditBucket(draft, draft))
        assertEquals("0", myFoodReviewEditBucket(draft, draft.copy(name = "Corrected")))
        assertEquals("10-30%", myFoodReviewEditBucket(draft, draft.copy(nutrients = mapOf("kcal" to 120.0))))
        assertEquals("", myFoodReviewEditBucket(draft, draft.copy(portion = 200.0)))
        assertEquals("", myFoodReviewEditBucket(draft, draft.copy(nutrients = emptyMap())))
        assertNull(myFoodReviewEditSummary(null, "0"))
        val store = LearningReceiptStore()
        val key = myFoodLearningKey("synthetic")
        store.recordTurn("turn", key, LearningSummary(skill = "my_food_draft", outcome = "proposal_ready",
            attempts = 1, inputTokens = 100, pricedCalls = 1, knownCostMicros = 25), store.generation())
        val receipt = requireNotNull(store.take(key))
        assertNull(myFoodReviewEditSummary(receipt, null))
        assertNull(myFoodReviewEditSummary(receipt, "raw calories"))
        val edit = requireNotNull(myFoodReviewEditSummary(receipt, "10-30%"))
        assertEquals("my_food_draft", edit.skill)
        assertEquals("user_edited", edit.outcome)
        assertEquals(0L, edit.inputTokens)
        assertEquals(0L, edit.knownCostMicros)
        assertFalse(edit.costMatched)
        assertEquals(25L, learningReviewSummary("confirmed", null, null, false, receipt).knownCostMicros)
        assertNull(myFoodReviewEditSummary(store.take(key), "10-30%"))
    }

    @Test fun `OB-L2 My Foods draft retry costs are matched once and retain the surface skill`() {
        val store = LearningReceiptStore()
        val generation = store.generation()
        val draft = myFoodLearningKey("session")
        val turn = myFoodTurnLearningKey("message")
        val failure = LearningSummary(skill = "my_food_editor", outcome = "provider_failure",
            attempts = 1, inputTokens = 20, pricedCalls = 1, knownCostMicros = 4,
            initialRouteReason = "text", activeMs = 10)
        store.recordTurn(turn, null, failure, generation)
        store.recordTurn(turn, draft, failure.copy(skill = "my_food_draft",
            outcome = "proposal_ready", retry = true), generation)
        val receipt = requireNotNull(store.take(draft))
        val review = learningReviewSummary("confirmed", null, null, false, receipt)
        assertEquals("my_food_draft", review.skill)
        assertEquals(2, review.taskExecutions)
        assertEquals(40L, review.inputTokens)
        assertEquals(8L, review.knownCostMicros)
        assertTrue(review.taskComplete)
        assertNotNull(review.sanitized())
        assertNull(store.take(draft))
        assertNull(store.take("session"))
    }

    @Test fun `OB-L2 latest My Foods proposal replaces old receipt and consent reset clears it`() {
        val store = LearningReceiptStore()
        val key = myFoodLearningKey("session")
        val first = LearningSummary(skill = "my_food_draft", outcome = "proposal_ready",
            attempts = 1, inputTokens = 5)
        store.recordTurn(myFoodTurnLearningKey("one"), key, first, store.generation())
        store.recordTurn(myFoodTurnLearningKey("two"), key, first.copy(inputTokens = 10), store.generation())
        val reply = store.recordTurn(myFoodTurnLearningKey("three"), null,
            first.copy(skill = "my_food_reply", outcome = "reply_ready"), store.generation())
        assertNotNull(reply)
        val review = learningReviewSummary("discarded", null, null, false, requireNotNull(store.take(key)))
        assertEquals("my_food_draft", review.skill)
        assertEquals(10L, review.inputTokens)
        assertNotNull(review.sanitized())
        val generation = store.generation()
        store.recordTurn(myFoodTurnLearningKey("four"), key, first, generation)
        store.clear()
        store.recordTurn(myFoodTurnLearningKey("five"), key, first, generation)
        assertNull(store.take(key))
    }

    @Test fun `OB-L2 logical reply adds retry metrics and preserves original photo count`() {
        val store = LearningReceiptStore()
        val generation = store.generation()
        val first = LearningSummary(outcome = "provider_failure", attempts = 1, inputTokens = 20,
            initialRouteReason = "photo", photoCount = 2, activeMs = 100, pricedCalls = 1)
        assertNull(store.recordTurn("turn", null, first, generation))
        val reply = requireNotNull(store.recordTurn("turn", null, first.copy(outcome = "reply_ready",
            retry = true, initialRouteReason = "text", firstTextMs = 30, activeMs = 80), generation))
        assertEquals(2, reply.taskExecutions)
        assertTrue(reply.taskComplete)
        assertEquals(40L, reply.inputTokens)
        assertEquals(2, reply.photoCount!!)
        assertEquals("photo", reply.initialRouteReason)
        assertEquals(130L, reply.firstTextMs!!)
        assertEquals(180L, reply.activeMs!!)
        assertNotNull(reply.sanitized())
        val partial = requireNotNull(store.recordTurn("missing", null, first.copy(outcome = "reply_ready", retry = true), generation))
        assertFalse(partial.taskComplete)
        assertNull(partial.activeMs)
        assertNull(partial.photoCount)
    }

    @Test fun `OB-L2 discarded review consumes cost and edit buckets reveal no calories`() {
        val store = LearningReceiptStore()
        val summary = LearningSummary(outcome = "proposal_ready", attempts = 1, inputTokens = 5, photoCount = 0, activeMs = 5)
        store.recordTurn("turn", "proposal", summary, store.generation())
        val review = learningReviewSummary("discarded", null, null, false, store.take("proposal"))
        assertTrue(review.costMatched)
        assertEquals(5L, review.inputTokens)
        assertNotNull(review.sanitized())
        assertNull(store.take("proposal"))
        assertEquals("0", calorieEditBucket(100.0, 100.0))
        assertEquals("<10%", calorieEditBucket(100.0, 109.0))
        assertEquals("10-30%", calorieEditBucket(100.0, 70.0))
        assertEquals(">30%", calorieEditBucket(100.0, 0.0))
        assertEquals("", calorieEditBucket(0.0, 5.0))
    }
    @Test fun `OB-L2 captures initial route and first nonblank text once across provider calls`() {
        val execution = LearningExecution(0L).apply {
            attempts = 1
            recordRoute(com.piyushdoorwar.ahaarly.core.chat.RouteReason.TEXT)
            observeText(" ", 1_000_000L)
        }
        assertNull(execution.event("reply_ready", endNanos = 2_000_000L).learning?.firstTextMs)
        execution.observeText("synthetic text", 5_000_000L)
        execution.attempts++
        execution.recordRoute(com.piyushdoorwar.ahaarly.core.chat.RouteReason.ESCALATION)
        execution.observeText("later", 10_000_000L)
        val event = execution.event("reply_ready", endNanos = 20_000_000L)
        val summary = requireNotNull(event.learning)
        assertEquals("text", summary.initialRouteReason)
        assertEquals(5L, summary.firstTextMs!!)
        assertNotNull(summary.sanitized())
        assertNull(summary.copy(initialRouteReason = "private").sanitized())
        assertNull(summary.copy(firstTextMs = -1).sanitized())
        assertFalse(TelemetryScrubber.encodeEvent(event).contains("synthetic text"))
        assertNull(LearningSummary().firstTextMs)
    }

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

    @Test fun `RSI-03 instrumented quality and write audit are bounded and anonymous`() {
        val execution = LearningExecution(0).apply { skill = "my_food_draft"; attempts = 1 }
        val summary = requireNotNull(execution.event("proposal_ready").learning)
        assertTrue(summary.qualityObserved)
        assertNotNull(summary.sanitized())
        assertNull(summary.copy(outcome = "confirmed").sanitized())
        assertFalse(LearningSummary().qualityObserved)
        val audit = WriteAuditSummary(2, 1, 3)
        val raw = TelemetryEvent("learning", "write_audit", detail = "private-example", writeAudit = audit)
        val clean = requireNotNull(TelemetryScrubber.sanitizeEvent(raw))
        assertEquals(audit, clean.writeAudit)
        assertFalse(TelemetryScrubber.encodeEvent(clean).contains("private-example"))
        assertNull(TelemetryScrubber.sanitizeEvent(raw.copy(writeAudit = WriteAuditSummary(2, 3, 0))))
        assertNull(TelemetryScrubber.sanitizeEvent(raw.copy(writeAudit = WriteAuditSummary(0, 0, 0))))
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

    @Test fun `RSI-03 explicit retry chain includes failed execution costs once without uploading local keys`() {
        val receipts = LearningReceiptStore(2)
        val generation = receipts.generation()
        val failed = LearningSummary(skill = "food_proposal", outcome = "provider_failure",
            knownCostMicros = 200, pricedCalls = 1, unknownCostCalls = 1, modelVersion = "claude-haiku-5-5")
        val ready = failed.copy(outcome = "proposal_ready", retry = true, knownCostMicros = 300,
            unknownCostCalls = 0, modelVersion = "claude-sonnet-5")
        receipts.recordTurn("local-turn", null, failed, generation)
        receipts.recordTurn("local-turn", "local-proposal", ready, generation)
        val review = learningReviewSummary("confirmed", null, null, false, receipts.take("local-proposal"))
        assertEquals(500L, review.knownCostMicros)
        assertEquals(2, review.pricedCalls)
        assertEquals(1, review.unknownCostCalls)
        assertEquals(2, review.taskExecutions)
        assertTrue(review.taskComplete)
        assertEquals("mixed", review.modelVersion)
        assertNotNull(review.sanitized())
        assertNull(receipts.take("local-proposal"))
        assertFalse(TelemetryScrubber.encodeEvent(TelemetryEvent("learning", "proposal_review", learning = review)).contains("local-"))
    }

    @Test fun `RSI-03 missing retry prefix and opt out stay incomplete`() {
        val receipts = LearningReceiptStore(1)
        val failed = LearningSummary(outcome = "invalid", pricedCalls = 1)
        val ready = failed.copy(outcome = "proposal_ready", retry = true)
        val generation = receipts.generation()
        receipts.recordTurn("one", null, failed, generation)
        receipts.recordTurn("two", null, failed, generation)
        receipts.recordTurn("one", "p", ready, generation)
        val partial = learningReviewSummary("confirmed", null, null, false, receipts.take("p"))
        assertEquals(1, partial.taskExecutions)
        assertFalse(partial.taskComplete)
        receipts.clear()
        receipts.recordTurn("two", "p", ready, generation)
        assertNull(receipts.take("p"))
        receipts.recordTurn("fresh", "p", ready.copy(retry = false), receipts.generation())
        assertTrue(learningReviewSummary("confirmed", null, null, false, receipts.take("p")).taskComplete)
        assertNull(partial.copy(taskExecutions = 0, taskComplete = true).sanitized())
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
    @Test fun `OB-L2 newer draft classifies old cost once and duplicate terminal cannot replace it`() {
        val store = LearningReceiptStore()
        val key = myFoodLearningKey("session")
        val first = LearningSummary(skill = "my_food_draft", outcome = "proposal_ready",
            attempts = 1, inputTokens = 10, knownCostMicros = 3)
        val generation = store.generation()
        assertNull(store.recordTurnObserved("first", key, first, generation).superseded)
        val replaced = requireNotNull(store.recordTurnObserved("second", key,
            first.copy(inputTokens = 20), generation).superseded)
        assertEquals("superseded", replaced.outcome)
        assertEquals(10L, replaced.inputTokens)
        assertTrue(replaced.costMatched)
        assertNotNull(replaced.sanitized())
        assertFalse(store.recordTurnObserved("first", key, first, generation).accepted)
        assertFalse(store.recordTurnObserved("second", key, first, generation).accepted)
        assertEquals(20L, store.take(key)?.inputTokens)
        assertNull(store.take(key))
        val action = LearningSummary(skill = "app_action", outcome = "action_executed")
        assertNotNull(action.sanitized())
        assertNull(action.copy(inputTokens = 1).sanitized())
        assertNull(action.copy(skill = "reply").sanitized())
        assertNull(TelemetryScrubber.sanitizeEvent(TelemetryEvent("learning", "message_outcome", learning = action)))
        assertNotNull(TelemetryScrubber.sanitizeEvent(TelemetryEvent("learning", "proposal_review", learning = action)))
    }
}
