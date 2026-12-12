package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.health.NutritionRetryOperation
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class FoodLogRetryFeedbackTest {
    private val day = LocalDate.parse("2026-12-12")
    private fun row(id: String, status: String, version: Long = 1) = FoodEntry(
        id = id, date = day.toString(), eaten_at = 1, eaten_at_offset = 0, meal_type = "lunch",
        name = "Fixture", brand = null, quantity = 1.0, unit = "g", kcal = 1.0,
        protein_g = 0.0, carbs_g = 0.0, fat_g = 0.0, fiber_g = null, nutrients = "{}",
        confidence = "high", note = null, source = "manual", proposal_message_id = null,
        status = status, hc_version = version, created_at = 1, updated_at = 1)

    @Test fun `LK-20 LK-24 scoped retry counts actual current receipts not returned calls`() {
        val write = LogRetryTarget.from(row("write", "sync_failed"))!!
        val removal = LogRetryTarget.from(row("remove", "pending_delete"))!!
        val attempt = FoodLogRetryFeedback(day, listOf(write, removal), all = true)
        assertTrue(attempt.pending)
        assertTrue(attempt.writing("write"))
        assertTrue(attempt.removing("remove"))
        assertFalse(attempt.writing("unrelated"))
        val partial = attempt.finish(mapOf("write" to row("write", "sync_failed"), "remove" to null))
        assertEquals(1, partial.remaining)
        assertTrue(partial.failed)
        assertFalse(partial.pending)
        assertFalse(partial.writing("write"))
        assertEquals("1 entry still needs attention.", partial.message)
        val done = attempt.finish(mapOf("write" to row("write", "synced"), "remove" to null))
        assertEquals(0, done.remaining)
        assertFalse(done.failed)
        assertEquals("Health Connect updated.", done.message)
    }

    @Test fun `LK-26 missing write or changed version never reports sync and unknown removal is unresolved`() {
        val write = LogRetryTarget("write", 1, NutritionRetryOperation.WRITE)
        val removal = LogRetryTarget("remove", 1, NutritionRetryOperation.DELETE)
        val attempt = FoodLogRetryFeedback(day, listOf(write, removal))
        assertEquals(2, attempt.finish(emptyMap()).remaining)
        assertEquals(1, attempt.finish(mapOf("write" to row("write", "synced", 2), "remove" to null)).remaining)
        assertFalse(write.completed(null))
        assertTrue(attempt.interrupted().failed)
        assertFalse(attempt.interrupted().pending)
        assertNull(LogRetryTarget.from(row("done", "synced")))
        assertEquals("Nothing to retry.", FoodLogRetryFeedback(day, emptyList()).finish(emptyMap()).message)
    }

    @Test fun `LK-27 confirmed row without a running write remains recoverable`() {
        assertFalse(logSyncPending("confirmed", false, false))
        assertTrue(logSyncPending("confirmed", false, true))
        assertTrue(logSyncPending("sync_failed", true, false))
        assertFalse(logSyncPending("synced", false, true))
    }
}
