package com.piyushdoorwar.ahaarly.data.db

import org.junit.Assert.*
import org.junit.Test

class ProposalEditGuardTest {
    private val message = ChatMessage(id = "answer", date = "2026-12-12", role = "assistant",
        text = null, api_content = "[]", created_at = 1, chat_id = "chat")
    private val food = FoodEntry(id = "food", date = "2026-12-12", eaten_at = 1, eaten_at_offset = 0,
        meal_type = "lunch", name = "Milk coffee", brand = null, quantity = 250.0, unit = "ml",
        kcal = 100.0, protein_g = 5.0, carbs_g = 10.0, fat_g = 4.0, fiber_g = null, nutrients = "{}",
        confidence = "medium", note = null, proposal_message_id = message.id, status = "proposed",
        created_at = 1, updated_at = 1)
    private val drink = DrinkEntry("drink", food.date, food.eaten_at, food.eaten_at_offset, "Milk coffee",
        true, 250.0, food.id, message.id, DRINK_PROPOSED)

    @Test fun CF_04a_unchanged_food_and_drink_snapshots_are_editable() {
        requireCurrentProposal(food, food.copy(), message)
        requireCurrentProposal(drink, drink.copy(), message)
    }

    @Test fun CF_04a_missing_changed_or_confirmed_food_is_not_overwritten() {
        listOf(null, food.copy(name = "New name"), food.copy(updated_at = 2),
            food.copy(status = "confirmed")).forEach { actual ->
            assertThrows(StaleProposalEdit::class.java) { requireCurrentProposal(food, actual, message) }
        }
        assertThrows(StaleProposalEdit::class.java) {
            requireCurrentProposal(food.copy(status = "confirmed"), food.copy(status = "confirmed"), message)
        }
    }

    @Test fun DH_12a_missing_changed_or_confirmed_drink_is_not_overwritten() {
        listOf(null, drink.copy(volumeMl = 300.0), drink.copy(syncVersion = 2),
            drink.copy(status = DRINK_LOCAL)).forEach { actual ->
            assertThrows(StaleProposalEdit::class.java) { requireCurrentProposal(drink, actual, message) }
        }
    }

    @Test fun CF_04a_resolved_or_missing_message_blocks_edit_and_remove_even_if_rows_remain() {
        listOf(null, message.copy(proposal_resolution = "superseded"),
            message.copy(proposal_resolution = "target_changed"), message.copy(id = "other"),
            message.copy(role = "user")).forEach { actual ->
            assertThrows(StaleProposalEdit::class.java) { requireCurrentProposal(food, food, actual) }
            assertThrows(StaleProposalEdit::class.java) { requireCurrentProposal(drink, drink, actual) }
        }
    }

    @Test fun DH_12a_linked_proposal_edit_changes_volume_day_and_time_without_confirming() {
        val edited = food.copy(quantity = 500.0, date = "2026-12-11", eaten_at = 1234, eaten_at_offset = 19800)
        val revised = drink.withFoodEdit(food, edited)
        assertEquals(500.0, revised.volumeMl, 0.01)
        assertEquals(edited.date, revised.date)
        assertEquals(edited.eaten_at, revised.consumedAt)
        assertEquals(edited.eaten_at_offset, revised.offsetSeconds)
        assertEquals(DRINK_PROPOSED, revised.status)
        assertEquals(food.id, revised.foodEntryId)
    }
}
