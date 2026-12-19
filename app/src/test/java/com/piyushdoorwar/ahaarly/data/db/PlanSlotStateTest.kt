package com.piyushdoorwar.ahaarly.data.db

import org.junit.Assert.assertEquals
import org.junit.Test

class PlanSlotStateTest {
    private fun row(status: String, message: String = "m1", meal: String = "lunch", date: String = "2026-12-17") =
        FoodEntry(id = "f-$status-$message", date = date, eaten_at = 0, eaten_at_offset = 0, meal_type = meal, name = "Dal",
            brand = null, quantity = 1.0, unit = "serving", kcal = 200.0, protein_g = 8.0, carbs_g = 30.0, fat_g = 5.0,
            fiber_g = null, nutrients = "{}", confidence = "medium", note = null, source = "manual",
            proposal_message_id = message, created_at = 0, updated_at = 0, status = status)
    private val links = listOf(planSlotLink("m1", "lunch", "2026-12-17"))

    @Test fun MP_66_state_follows_the_linked_rows_without_a_stored_flag() {
        assertEquals(PlanMealState.AVAILABLE, slotState("lunch", "2026-12-17", links, emptyList()))
        assertEquals(PlanMealState.PENDING, slotState("lunch", "2026-12-17", links, listOf(row("proposed"))))
        assertEquals(PlanMealState.LOGGED, slotState("lunch", "2026-12-17", links, listOf(row("proposed"), row("confirmed", "m1"))))
    }

    @Test fun MP_66_other_slots_days_and_unlinked_messages_do_not_count() {
        val entries = listOf(row("confirmed"))
        assertEquals(PlanMealState.AVAILABLE, slotState("dinner", "2026-12-17", links, entries))
        assertEquals(PlanMealState.AVAILABLE, slotState("lunch", "2026-12-18", links, entries))
        assertEquals(PlanMealState.AVAILABLE, slotState("lunch", "2026-12-17", emptyList(), entries))
    }
}
