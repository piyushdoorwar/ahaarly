package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoggedFoodEditTest {
    private val original = FoodEntry(
        id = "logged-roti", date = "2026-12-08", eaten_at = 1796715000000L, eaten_at_offset = 19800,
        meal_type = "lunch", name = "Invented roti", brand = null, quantity = 1.0, unit = "piece",
        kcal = 120.0, protein_g = 2.0, carbs_g = 18.0, fat_g = 3.0, fiber_g = 1.0,
        nutrients = """{"sodium":4.275}""", confidence = "high", note = null,
        status = "synced", proposal_message_id = "original-proposal", hc_record_id = "health-record",
        hc_version = 3, created_at = 15L, updated_at = 20L,
    )
    private val revised = original.copy(id = "staged-edit", quantity = 2.0, kcal = 240.0, status = "proposed",
        proposal_message_id = "edit-proposal", edit_snapshot = Json.encodeToString(original))

    @Test fun `SK-52 rejects identical data and missing logged extra nutrients`() {
        val removed = revised.copy(nutrients = "{}")
        assertTrue(validateLoggedEdit(original, removed, 0, "Make it two").single().startsWith("items[0].values.sodium: removed"))
        assertTrue(validateLoggedEdit(original, removed.copy(note = "Removed sodium"), 0, "Remove sodium").isEmpty())
        assertEquals(listOf("items[0]: no change from the logged entry"), validateLoggedEdit(original, original, 0, ""))
        assertTrue(validateLoggedEdit(original, revised.copy(date = "2026-12-07"), 0, "That was yesterday").isEmpty())
    }

    @Test fun `SK-55 approving an edit upserts one logged food and one Health Connect client record`() {
        val applied = original.confirmedEdit(revised, now = 30L)
        val receipt = revised.copy(status = EDIT_APPLIED)
        val local = mutableMapOf(original.id to original, revised.id to revised)
        val first = NutritionRecordMapper.toRecord(original.foodItem())
        val updated = NutritionRecordMapper.toRecord(applied.foodItem())
        val healthConnect = mutableMapOf(first.metadata.clientRecordId to first)
        local[applied.id] = applied
        local[receipt.id] = receipt
        healthConnect[updated.metadata.clientRecordId] = updated
        assertEquals(listOf(applied), local.values.filter(FoodEntry::isLogged))
        assertEquals(original.proposal_message_id, applied.proposal_message_id)
        assertEquals(original.hc_record_id, applied.hc_record_id)
        assertEquals(original, receipt.editOriginal())
        assertEquals(1, healthConnect.size)
        assertEquals(4L, healthConnect.values.single().metadata.clientRecordVersion)
        assertEquals(240.0, requireNotNull(healthConnect.values.single().energy).inKilocalories, 1e-9)
    }

    @Test fun `SK-57 a concurrent edit or deletion invalidates a reviewed target`() {
        val snapshot = requireNotNull(revised.editOriginal())
        assertTrue(snapshot.matchesEditTarget(original.copy(status = "sync_failed", sync_error = "Test error")))
        assertFalse(snapshot.matchesEditTarget(original.confirmedEdit(revised, now = 30L)))
        assertFalse(snapshot.matchesEditTarget(original.copy(status = "pending_delete")))
        assertFalse(snapshot.matchesEditTarget(null))
    }

    @Test fun `SK-58 replacing a proposal requires an open card and reports discard`() {
        assertEquals("replaces_open_proposal: no open proposal", replacementProblem(null, 1, 0))
        assertNull(replacementProblem("open-proposal", 1, 0))
        assertEquals("pending", proposalStatus(listOf(revised), emptyList(), null))
        assertEquals("discarded", proposalStatus(listOf(revised), emptyList(), PROPOSAL_SUPERSEDED))
    }
}
