package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeReviewDraftTest {
    private val entry = FoodEntry(
        id = "scan", date = "2026-12-11", eaten_at = 1, eaten_at_offset = 0,
        meal_type = "snack", name = "Milk", brand = null, quantity = 100.0, unit = "ml",
        kcal = 60.0, protein_g = 3.0, carbs_g = 5.0, fat_g = 3.0, fiber_g = null, nutrients = "{}",
        confidence = "high", note = null, source = "barcode", proposal_message_id = null,
        created_at = 1, updated_at = 1,
    )

    @Test fun BC_05_LK_19_only_matching_local_commit_dismisses_review() {
        val draft = BarcodeReviewDraft(entry, null, false)
        assertEquals(draft, draft.afterLocalSave("unrelated"))
        assertNull(draft.afterLocalSave("scan"))
    }

    @Test fun BC_05_LK_19_edit_retains_id_and_web_consent_requirement() {
        val food = MyFood(source = MyFoodSource.WEB_SEARCH)
        val draft = BarcodeReviewDraft(entry, food, true)
        val edited = draft.edited(entry.copy(id = "replacement", kcal = 90.0))
        assertEquals("scan", edited.entry.id)
        assertEquals(90.0, edited.entry.kcal, 0.0)
        assertEquals(food, edited.saveFood)
        assertTrue(edited.needsWebConfirmation)
        assertFalse(edited.copy(saveFood = null).needsWebConfirmation)
        assertFalse(edited.copy(webResult = false).needsWebConfirmation)
    }
}
