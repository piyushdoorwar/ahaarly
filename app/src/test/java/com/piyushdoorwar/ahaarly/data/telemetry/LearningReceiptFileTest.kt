package com.piyushdoorwar.ahaarly.data.telemetry

import android.app.Application
import com.piyushdoorwar.ahaarly.core.telemetry.LearningReceiptStore
import com.piyushdoorwar.ahaarly.core.telemetry.LearningSummary
import com.piyushdoorwar.ahaarly.core.telemetry.learningReviewSummary
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class LearningReceiptFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val failed = LearningSummary(skill = "food_proposal", outcome = "provider_failure",
        knownCostMicros = 200, pricedCalls = 1, unknownCostCalls = 1, modelVersion = "claude-haiku-5-5")
    private val ready = failed.copy(outcome = "proposal_ready", retry = true, knownCostMicros = 300,
        unknownCostCalls = 0, modelVersion = "claude-sonnet-5")

    @Test fun restart_preserves_prefix_and_consumes_proposal_once() {
        val file = File(folder.root, "learning")
        fun store() = LearningReceiptStore(persistence = LearningReceiptFile(file))
        store().let { it.recordTurn("private-turn", null, failed, it.generation()) }
        assertFalse(file.readText().contains("private-turn"))
        store().let { it.recordTurn("private-turn", "private-proposal", ready, it.generation()) }
        assertFalse(file.readText().contains("private-proposal"))
        val review = learningReviewSummary("confirmed", null, null, false, store().take("private-proposal"))
        assertEquals(500L, review.knownCostMicros)
        assertEquals(2, review.taskExecutions)
        assertEquals(1, review.unknownCostCalls)
        assertTrue(review.taskComplete)
        assertNull(store().take("private-proposal"))
    }

    @Test fun expiry_and_opt_out_never_restore_old_costs() {
        val file = File(folder.root, "learning")
        var time = 100_000_000L
        fun store() = LearningReceiptStore(persistence = LearningReceiptFile(file), now = { time })
        val first = store()
        first.recordTurn("turn", null, failed, first.generation())
        time += LearningReceiptStore.MAX_AGE_MS + 1
        val restarted = store()
        restarted.recordTurn("turn", "proposal", ready, restarted.generation())
        val partial = requireNotNull(store().take("proposal"))
        assertFalse(partial.taskComplete)
        assertEquals(300L, partial.knownCostMicros)
        first.clear()
        val current = store()
        val epoch = current.generation()
        current.recordTurn("other", null, failed, epoch)
        assertTrue(current.clear())
        assertFalse(file.exists())
        current.recordTurn("other", "late", ready, epoch)
        assertNull(store().take("late"))
    }

    @Test fun corrupt_checkpoint_produces_partial_retry() {
        val file = File(folder.root, "learning").apply { writeText("not json") }
        val store = LearningReceiptStore(persistence = LearningReceiptFile(file))
        store.recordTurn("turn", "proposal", ready, store.generation())
        val result = requireNotNull(store.take("proposal"))
        assertFalse(result.taskComplete)
        assertEquals(300L, result.knownCostMicros)
    }
    @Test fun completed_turns_and_action_claims_survive_restart_without_recreating_cost_receipts() {
        val file = File(folder.root, "completed")
        fun store() = LearningReceiptStore(persistence = LearningReceiptFile(file))
        val reply = failed.copy(outcome = "reply_ready")
        assertNotNull(store().let { it.recordTurn("reply", null, reply, it.generation()) })
        assertNull(store().let { it.recordTurn("reply", null, reply, it.generation()) })
        store().let { it.recordTurn("draft", "proposal", ready.copy(retry = false), it.generation()) }
        assertNotNull(store().take("proposal"))
        store().let { assertFalse(it.recordTurnObserved("draft", "proposal", ready, it.generation()).accepted) }
        assertNull(store().take("proposal"))
        assertTrue(store().let { it.claimAction("private-action", it.generation()) })
        assertFalse(store().let { it.claimAction("private-action", it.generation()) })
        assertFalse(file.readText().contains("private-action"))
        val s = store()
        val epoch = s.generation()
        assertTrue(s.clear())
        assertFalse(s.claimAction("private-action", epoch))
    }
}
