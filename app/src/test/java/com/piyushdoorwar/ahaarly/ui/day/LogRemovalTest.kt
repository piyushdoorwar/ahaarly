package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.StaleLogRemoval
import com.piyushdoorwar.ahaarly.data.db.validateLogRemovalSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LogRemovalTest {
    private val entry = FoodEntry(id = "a", date = "2026-12-12", eaten_at = 0, eaten_at_offset = 0,
        meal_type = "lunch", name = "Milk", brand = null, quantity = 1.0, unit = "cup", kcal = 100.0,
        protein_g = 4.0, carbs_g = 10.0, fat_g = 4.0, fiber_g = null, nutrients = "{}", confidence = "high",
        note = null, proposal_message_id = null, status = "synced", created_at = 0, updated_at = 0)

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

    @Test fun FL_17_FL_19_a_local_failure_is_one_message_and_success_says_nothing_here() = runBlocking {
        val messages = mutableListOf<String>()
        executeLogRemoval({ messages += it }) { }
        assertTrue(messages.isEmpty())
        executeLogRemoval({ messages += it }) { throw StaleLogRemoval() }
        executeLogRemoval({ messages += it }) { throw IllegalStateException("disk") }
        assertEquals(listOf("This entry changed, so it wasn't removed. Check it and try again.",
            "Couldn't remove the entry on this device. Try again."), messages)
    }
}
