package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class OrphanRecoveryAttemptTest {
    private val day = LocalDate.parse("2026-12-12")
    private val entry = FoodEntry(id = "client", date = day.toString(), eaten_at = 0, eaten_at_offset = 0,
        meal_type = "lunch", name = "Milk", brand = null, quantity = 1.0, unit = "cup", kcal = 100.0,
        protein_g = 4.0, carbs_g = 10.0, fat_g = 4.0, fiber_g = null, nutrients = "{}", confidence = "high",
        note = null, proposal_message_id = null, status = "synced", created_at = 0, updated_at = 0)
    private val record = OrphanRecord("hc", "Milk", ZonedDateTime.parse("2026-12-12T12:00:00Z"), 100.0, entry)

    @Test fun FL_18_duplicate_and_stale_confirmations_are_blocked() {
        val review = OrphanRecoveryAttempt(day, record, OrphanRecoveryKind.REMOVE)
        assertFalse(review.matches(day.plusDays(1), "hc"))
        assertFalse(review.matches(day, "other"))
        assertTrue(review.matches(day, "hc"))
        val active = requireNotNull(review.begin())
        assertTrue(active.busy)
        assertNull(active.begin())
        val failed = active.failed(OrphanRecoveryFailure("Try again"))
        assertEquals(record, failed.record)
        assertNotNull(failed.begin())
        assertNull(active.failed(OrphanRecoveryFailure("Changed", stale = true)).begin())
    }

    @Test fun FL_18_target_requires_own_record_matching_ids_and_no_local_entry() {
        assertTrue(matchesOrphanTarget(record, "hc", "client", true, false))
        assertFalse(matchesOrphanTarget(record, "hc", "client", false, false))
        assertFalse(matchesOrphanTarget(record, "hc", "client", true, true))
        assertFalse(matchesOrphanTarget(record, "hc", "different", true, false))
        assertFalse(matchesOrphanTarget(record, "other", "client", true, false))
        assertTrue(matchesOrphanTarget(record.copy(entry = null), "hc", null, true, false))
    }

    @Test fun FL_18_progress_errors_are_specific_to_operation_and_success_is_not_failure() = runBlocking {
        assertNull(executeOrphanRecovery(OrphanRecoveryKind.RESTORE) {})
        assertNull(executeOrphanRecovery(OrphanRecoveryKind.REMOVE) {})
        val restore = requireNotNull(executeOrphanRecovery(OrphanRecoveryKind.RESTORE) { error("disk") })
        val remove = requireNotNull(executeOrphanRecovery(OrphanRecoveryKind.REMOVE) { error("network") })
        assertTrue(restore.message.contains("add"))
        assertTrue(remove.message.contains("Health Connect"))
        assertFalse(restore.stale)
        assertFalse(remove.stale)
        assertTrue(requireNotNull(executeOrphanRecovery(OrphanRecoveryKind.REMOVE) { throw StaleOrphanRecovery() }).stale)
        assertFalse(requireNotNull(executeOrphanRecovery(OrphanRecoveryKind.REMOVE) { throw SecurityException() }).stale)
        assertFalse(requireNotNull(executeOrphanRecovery(OrphanRecoveryKind.RESTORE) { throw OrphanRecoveryUnavailable() }).stale)
    }

    @Test fun FL_18_cancellation_propagates() = runBlocking {
        try {
            executeOrphanRecovery(OrphanRecoveryKind.REMOVE) { throw CancellationException("cancel") }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
    }
}
