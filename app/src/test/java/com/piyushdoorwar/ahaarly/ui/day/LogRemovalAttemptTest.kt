package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.StaleLogRemoval
import com.piyushdoorwar.ahaarly.data.db.afterDrinkLocalCommit
import com.piyushdoorwar.ahaarly.data.db.validateLogRemovalSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LogRemovalAttemptTest {
    private val entry = FoodEntry(id = "a", date = "2026-12-12", eaten_at = 0, eaten_at_offset = 0,
        meal_type = "lunch", name = "Milk", brand = null, quantity = 1.0, unit = "cup", kcal = 100.0,
        protein_g = 4.0, carbs_g = 10.0, fat_g = 4.0, fiber_g = null, nutrients = "{}", confidence = "high",
        note = null, proposal_message_id = null, status = "synced", created_at = 0, updated_at = 0)

    @Test fun FL_17_duplicate_wrong_target_and_stale_review_are_blocked() {
        val review = LogRemovalAttempt(entry, null)
        assertNull(review.begin("other"))
        val pending = requireNotNull(review.begin("a"))
        assertFalse(pending.canDismiss("a"))
        assertNull(pending.begin("a"))
        val failed = pending.failed("Disk error", false)
        assertEquals(entry, failed.entry)
        assertTrue(failed.canDismiss("a"))
        assertNotNull(failed.begin("a"))
        assertNull(pending.failed("Changed", true).begin("a"))
    }

    @Test fun FL_17_snapshot_checks_reject_changed_or_unconfirmed_rows() {
        assertTrue(validateLogRemovalSnapshot(entry, entry))
        assertFalse(validateLogRemovalSnapshot(entry, null))
        val pending = entry.copy(status = "pending_delete")
        assertTrue(validateLogRemovalSnapshot(pending, pending))
        for (current in listOf(entry.copy(quantity = 2.0), entry.copy(status = "proposed"))) {
            try {
                validateLogRemovalSnapshot(if (current.status == "proposed") current else entry, current)
                fail("Stale review accepted")
            } catch (_: StaleLogRemoval) { }
        }
    }

    @Test fun FL_17_commit_notifies_before_remote_sync_and_failure_stays_remote() = runBlocking {
        val events = mutableListOf<String>()
        executeLogRemoval({ events += "committed" }, { _, _ -> fail("Local failure after commit") },
            { events += "remote" }) { committed ->
            afterDrinkLocalCommit(committed) {
                assertEquals(listOf("committed"), events)
                throw IllegalStateException("remote")
            }
            null
        }
        assertEquals(listOf("committed", "remote"), events)
    }

    @Test fun FL_17_precommit_errors_remain_inline_and_retryable_or_stale() = runBlocking {
        for (failure in listOf(IllegalStateException("disk"), StaleLogRemoval())) {
            var stale: Boolean? = null
            executeLogRemoval({ fail("Unexpected commit") }, { _, changed -> stale = changed },
                { fail("Unexpected remote error") }) { throw failure }
            assertEquals(failure is StaleLogRemoval, stale)
        }
    }

    @Test fun FL_17_returned_health_connect_error_never_reopens_review() = runBlocking {
        val events = mutableListOf<String>()
        executeLogRemoval({ events += "committed" }, { _, _ -> fail("Local failure") },
            { events += "remote" }) { committed ->
            committed()
            "Health Connect permission not granted"
        }
        assertEquals(listOf("committed", "remote"), events)
    }
}
