package com.piyushdoorwar.ahaarly.core.plan

import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.chat.SkillValidation
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedMealPlanTest {
    private val today = LocalDate.parse("2026-12-17")
    private fun item(name: String = "Dal", kcal: Double = 400.0, animals: List<String> = emptyList()) =
        PlannedItem(name, "1 bowl", kcal, 15.0, 50.0, 10.0, 6.0, animals, emptyList())
    private fun meal(slot: String, vararg items: PlannedItem) = PlannedMeal(slot, slot.replaceFirstChar(Char::titlecase), items.toList())
    private val all = MealSlots.all
    private fun apply(change: List<PlannedMeal>, current: FixedMealPlan = FixedMealPlan(), chosen: List<String> = all,
        preferences: FoodPreferences = FoodPreferences()) =
        FixedMealPlanning.apply(PlannerChange(change, ""), current, chosen, today, preferences, 2000, null)

    @Test fun MP_61_chosen_slots_follow_table_order_and_fall_back_to_every_slot() {
        assertEquals(listOf("lunch", "dinner"), MealSlots.chosen(setOf("dinner", "lunch")))
        assertEquals(all, MealSlots.chosen(emptySet()))
        assertEquals(all, MealSlots.chosen(setOf("brunch")))
    }

    @Test fun MP_63_a_change_replaces_only_the_listed_slots_and_empty_items_clear() {
        val plan = FixedMealPlan(mapOf("lunch" to meal("lunch", item("Roti")), "dinner" to meal("dinner", item("Paneer"))))
        val merged = plan.merge(listOf(meal("dinner", item("Khichdi"))))
        assertEquals("Roti", merged.meal("lunch")!!.items.single().name)
        assertEquals("Khichdi", merged.meal("dinner")!!.items.single().name)
        assertNull(merged.merge(listOf(PlannedMeal("dinner", "", emptyList()))).meal("dinner"))
    }

    @Test fun MP_63_a_valid_change_returns_the_merged_plan() {
        val result = apply(listOf(meal("lunch", item("Dal tadka", 700.0))))
        assertEquals("Dal tadka", (result as SkillValidation.Valid).payload.meal("lunch")!!.items.single().name)
    }

    @Test fun MP_63_a_rejected_change_is_not_valid_so_the_table_stays() {
        val vegetarian = FoodPreferences(diet = "vegetarian")
        val result = apply(listOf(meal("dinner", item("Chicken curry", 600.0, listOf("poultry")))), preferences = vegetarian)
        assertTrue(result is SkillValidation.Invalid)
    }

    @Test fun MP_63_duplicate_unknown_and_unplanned_slots_are_rejected() {
        assertTrue(apply(listOf(meal("lunch", item()), meal("lunch", item()))) is SkillValidation.Invalid)
        assertTrue(apply(listOf(meal("brunch", item()))) is SkillValidation.Invalid)
        assertTrue(apply(listOf(meal("snack", item())), chosen = listOf("lunch", "dinner")) is SkillValidation.Invalid)
        assertTrue(apply(emptyList()) is SkillValidation.Invalid)
    }

    @Test fun MP_31_the_calorie_floor_applies_only_when_every_chosen_slot_has_items() {
        // One small slot of a four-slot plan is fine; a full plan below the floor is not.
        assertTrue(apply(listOf(meal("snack", item("Chana", 100.0)))) is SkillValidation.Valid)
        val tiny = all.map { meal(it, item("Soup", 100.0)) }
        assertTrue(apply(tiny) is SkillValidation.Invalid)
    }

    @Test fun MP_63_clearing_every_slot_is_valid_and_leaves_an_empty_plan() {
        val plan = FixedMealPlan(mapOf("lunch" to meal("lunch", item())))
        val result = apply(listOf(PlannedMeal("lunch", "", emptyList())), plan) as SkillValidation.Valid
        assertEquals(false, result.payload.hasPlan(all))
    }

    @Test fun MP_62_chat_is_kept_to_a_small_window() {
        val chat = (1..40).map { PlannerMessage("user", "m$it") }
        assertEquals(FixedMealPlan.MAX_CHAT, FixedMealPlan().withChat(chat).chat.size)
        assertEquals("m40", FixedMealPlan().withChat(chat).chat.last().text)
    }

    @Test fun MP_63_planner_tool_schema_has_no_date_or_scope_and_allows_clearing() {
        val file = listOf("src/main/assets/planner_meal_plan.json", "app/src/main/assets/planner_meal_plan.json").map(::File).first { it.exists() }
        val tool = Json.parseToJsonElement(file.readText()).jsonObject
        val schema = tool.getValue("input_schema").jsonObject
        assertEquals("propose_meal_plan", tool.getValue("name").toString().trim('"'))
        assertTrue("food_date" !in schema.getValue("properties").jsonObject)
        assertTrue("scope" !in schema.getValue("properties").jsonObject)
        val items = schema.getValue("properties").jsonObject.getValue("meals").jsonObject.getValue("items").jsonObject
            .getValue("properties").jsonObject.getValue("items").jsonObject
        assertEquals("0", items.getValue("minItems").toString())
    }

    private val planned = FixedMealPlan(mapOf("lunch" to meal("lunch", item("Roti", 200.0), item("Dal", 300.0)), "dinner" to meal("dinner", item("Paneer", 500.0))))

    @Test fun MP_75_a_change_stamps_the_planned_on_date_and_an_old_plan_leads_with_plan_my_day() {
        val plan = (apply(listOf(meal("lunch", item("Dal tadka", 700.0)))) as SkillValidation.Valid).payload
        assertEquals("2026-12-17", plan.plannedOn)
        assertEquals(listOf("Plan my day", "Swap lunch for something lighter"), PlanGlance.prompts(plan, all, "lunch", today.plusDays(1)))
        assertEquals(listOf("Plan my day", "Swap lunch for something lighter"), PlanGlance.prompts(plan.copy(plannedOn = null), all, "lunch", today))
        assertEquals(listOf("Swap lunch for something lighter", "More protein at lunch"), PlanGlance.prompts(plan, all, "lunch", today))
    }

    @Test fun MP_76_an_amount_scales_every_nutrient_and_keeps_the_portion_honest() {
        val edited = planned.editItem("lunch", 0, "1 bowl", 2.0).meal("lunch")!!.items[0]
        assertEquals(400.0, edited.calories, 0.001)
        assertEquals(30.0, edited.protein, 0.001)
        assertEquals("2 × 1 bowl", edited.portion)
        val again = planned.editItem("lunch", 0, "1 bowl", 2.0).editItem("lunch", 0, "2 × 1 bowl", 0.5).meal("lunch")!!.items[0]
        assertEquals("0.5 × 1 bowl", again.portion)
        // A portion saved with the earlier fraction signs is still replaced, not stacked.
        for (old in listOf("½ × 1 bowl", "¾ × 1 bowl", "1½ × 1 bowl")) {
            val item = planned.meal("lunch")!!.items[0].copy(portion = old)
            assertEquals("2 × 1 bowl", PlanEdit.scaled(item, 2.0, null).portion)
        }
        assertEquals("3 rotis", planned.editItem("lunch", 0, "3 rotis", 1.0).meal("lunch")!!.items[0].portion)
        assertEquals(200.0, planned.editItem("lunch", 0, "1 bowl", 1.0).meal("lunch")!!.items[0].calories, 0.001)
    }

    @Test fun MP_76_removing_an_item_and_then_the_last_item_clears_the_slot() {
        val one = planned.removeItem("lunch", 0)
        assertEquals(listOf("Dal"), one.meal("lunch")!!.items.map { it.name })
        assertNull(one.removeItem("lunch", 0).meal("lunch"))
        assertEquals(one, one.removeItem("lunch", 5))
    }

    @Test fun MP_77_undo_restores_one_level_after_a_change_or_an_edit_and_clear_drops_it() {
        assertNull(planned.undone().undo)
        val dated = planned.copy(plannedOn = "2026-12-10")
        val changed = dated.merge(listOf(meal("dinner", item("Khichdi"))), "2026-12-17")
        assertEquals("2026-12-17", changed.plannedOn)
        val back = changed.undone()
        assertEquals("Paneer", back.meal("dinner")!!.items.single().name)
        assertEquals("2026-12-10", back.plannedOn)
        assertNull(back.undo)
        val edited = dated.editItem("lunch", 0, null, 2.0)
        assertEquals(dated.slots, edited.undone().slots)
        assertEquals(null, changed.cleared().undo)
    }
}
