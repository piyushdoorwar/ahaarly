package com.piyushdoorwar.ahaarly.core.plan

import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanGlanceTest {
    private fun item(name: String, kcal: Double, p: Double, c: Double, f: Double) =
        PlannedItem(name, "1 bowl", kcal, p, c, f, 2.0, emptyList(), emptyList())
    private val all = MealSlots.all
    private val plan = FixedMealPlan().merge(listOf(
        PlannedMeal("lunch", "Dal and roti", listOf(item("Invented dal", 210.0, 11.0, 27.0, 7.0), item("Roti", 240.0, 8.0, 44.0, 4.0))),
        PlannedMeal("dinner", "Khichdi", listOf(item("Moong khichdi", 1500.0, 13.0, 49.0, 6.0))),
    ))

    @Test fun MP_74_meters_show_value_against_target_and_stay_full_past_it() {
        val calories = PlanGlance.meter("Calories", plan.kcal(all), 2000, "kcal")
        assertEquals("1,950 of 2,000 kcal", calories.text)
        assertEquals(0.975f, calories.fill!!, 0.001f)
        assertEquals(1f, PlanGlance.meter("Protein", 120.0, 90, "g").fill!!, 0f)
        val noTarget = PlanGlance.meter("Protein", 32.0, null, "g")
        assertEquals("32 g", noTarget.text)
        assertNull(noTarget.fill)
    }

    @Test fun MP_74_day_macros_meal_line_and_tab_calories() {
        assertEquals("Carbs 120 g · Fat 17 g · Estimates, not medical advice.", PlanGlance.dayMacros(plan, all))
        assertEquals("450 kcal · 19 g protein · 71 g carbs · 11 g fat", PlanGlance.mealLine(plan.meal("lunch")!!.items))
        assertEquals("450 kcal", PlanGlance.slotCalories(plan, "lunch"))
        assertNull(PlanGlance.slotCalories(plan, "snack"))
    }

    @Test fun MP_74_prompt_chips_follow_the_selected_meal() {
        assertEquals(listOf("Plan my day"), PlanGlance.prompts(FixedMealPlan(), all, "lunch"))
        assertEquals(listOf("Plan my day", "Plan snack"), PlanGlance.prompts(plan, all, "snack"))
        assertEquals(listOf("Swap lunch for something lighter", "More protein at lunch"), PlanGlance.prompts(plan, all, "lunch"))
    }

    @Test fun MP_74_MP_71_clear_plan_lives_in_plan_options_and_the_composer_matches_chat() {
        val screen = File("src/main/java/com/piyushdoorwar/ahaarly/ui/plan/MealPlanScreen.kt").readText()
        assertTrue(screen.contains("\"Plan options\"") && screen.contains("ActionSheetRow(\"Clear plan\""))
        assertFalse(screen.contains("OutlinedTextField"))
        assertFalse(screen.contains("Planned today:"))
        assertTrue(screen.contains("PlannerComposer(") && screen.contains("BasicTextField("))
    }
}
