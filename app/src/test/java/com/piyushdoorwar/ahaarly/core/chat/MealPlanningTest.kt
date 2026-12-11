package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.core.model.PreferenceCatalog
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class MealPlanningTest {
    private val today = LocalDate.parse("2026-12-11")
    private val targets = DailyTargets(calories = 2000, protein = 100)
    private val item = PlannedItem("Dal and rice", "1 bowl", 1600.0, 80.0, 200.0, 50.0, 18.0,
        emptyList(), emptyList())
    private val plan = MealPlan(null, "full_day", listOf(PlannedMeal("lunch", "Dal and rice", listOf(item))), "")
    private fun checked(value: MealPlan = plan, preferences: FoodPreferences = FoodPreferences(),
        target: Int? = 2000, consumed: Double? = null) =
        MealPlanning.validate(value, today, today, preferences, target, consumed)
    private fun changed(value: PlannedItem) = plan.copy(meals = listOf(plan.meals.single().copy(items = listOf(value))))
    private fun bad(value: SkillValidation<MealPlan>) = assertTrue(value is SkillValidation.Invalid)

    @Test fun MP_10_digest_has_eight_dates_ignores_missing_days_and_preserves_targets() {
        val records = (1L..3L).map { offset ->
            DigestFood(today.minusDays(offset), "Dal", mapOf("kcal" to 2300.0, "protein_g" to 100.0))
        } + DigestFood(today, "Roti", mapOf("kcal" to 500.0))
        val digest = weekDigest(today, records, { targets }, true)
        assertEquals(8, digest.days.size)
        assertEquals(today.minusDays(7), digest.days.first().date)
        assertEquals(2300.0, requireNotNull(digest.average("kcal")), 0.01)
        assertEquals(900.0, requireNotNull(digest.threeDayNet), 0.01)
        assertEquals(500.0, requireNotNull(digest.todayEnergy), 0.01)
        assertTrue(digest.text().contains("no data"))
        assertTrue(digest.text().contains("fiber unknown"))
        assertTrue(digest.text().contains("2300/2000"))
    }

    @Test fun MP_10_digest_caps_dishes_and_length_keeps_unknown_values_and_summary() {
        val rows = (0L..7L).flatMap { offset ->
            (1..12).map { i -> DigestFood(today.minusDays(offset), "Dish $i " + "x".repeat(90),
                if (i == 1) mapOf("kcal" to 200.0) else emptyMap()) }
        }
        val digest = weekDigest(today, rows, { DailyTargets() }, false)
        assertEquals(8, digest.days.first().dishes.size)
        assertNull(digest.todayEnergy)
        assertNull(digest.threeDayNet)
        assertNull(digest.average("kcal"))
        assertTrue(digest.text().length <= 2000)
        assertTrue(digest.text().contains("Today so far: unknown"))
        assertTrue(digest.text().contains("partial"))
        assertFalse(digest.text().contains("fiber"))
    }

    @Test fun MP_20_MP_21_valid_plan_resolves_default_food_day_and_totals() {
        val result = checked() as SkillValidation.Valid
        assertEquals(today.toString(), result.payload.foodDate)
        assertEquals(1600.0, result.payload.calories, 0.01)
        assertEquals(80.0, result.payload.protein, 0.01)
        assertTrue(checked(plan.copy(foodDate = today.plusDays(1).toString())) is SkillValidation.Valid)
    }

    @Test fun MP_21_dates_slots_and_nonfinite_values_are_rejected() {
        bad(checked(plan.copy(foodDate = today.minusDays(1).toString())))
        bad(checked(plan.copy(scope = "week")))
        bad(checked(plan.copy(meals = plan.meals + plan.meals)))
        bad(checked(plan.copy(meals = emptyList())))
        bad(checked(changed(item.copy(calories = Double.NaN))))
        bad(checked(changed(item.copy(protein = -1.0))))
        bad(checked(plan.copy(note = "a".repeat(301))))
    }

    @Test fun MP_04_MP_21_rejects_allergens_diet_restrictions_dislikes_and_mistagged_items() {
        bad(checked(changed(item.copy(allergens = listOf("peanuts"))), FoodPreferences(allergies = setOf("peanuts"))))
        bad(checked(changed(item.copy(name = "Peanut chutney")), FoodPreferences(allergies = setOf("peanuts"))))
        bad(checked(changed(item.copy(animalProducts = listOf("poultry"))), FoodPreferences(diet = "vegetarian")))
        bad(checked(changed(item.copy(name = "Chicken curry")), FoodPreferences(diet = "vegetarian")))
        bad(checked(changed(item.copy(animalProducts = listOf("egg"))), FoodPreferences(diet = "vegan")))
        bad(checked(changed(item.copy(name = "Pork rice")), FoodPreferences(addOns = setOf("no_pork"))))
        bad(checked(changed(item.copy(name = "Potato curry")), FoodPreferences(diet = "jain")))
        bad(checked(changed(item.copy(name = "Okra curry")), FoodPreferences(avoidedFoods = listOf("OKRA"))))
        bad(checked(changed(item.copy(allergens = listOf("unrecognized")))))
        bad(checked(preferences = FoodPreferences(allergies = setOf("future_allergen"))))
    }

    @Test fun MP_31_MP_32_floor_and_rest_of_day_use_known_energy() {
        assertEquals(1500.0, MealPlanning.floor(2000), 0.01)
        assertEquals(1200.0, MealPlanning.floor(null), 0.01)
        bad(checked(changed(item.copy(calories = 1499.0))))
        bad(checked(changed(item.copy(calories = 1199.0)), target = null))
        val rest = changed(item.copy(calories = 500.0)).copy(scope = "rest_of_day")
        bad(checked(rest, consumed = null))
        bad(checked(rest, consumed = 999.0))
        assertTrue(checked(rest, consumed = 1000.0) is SkillValidation.Valid)
        bad(checked(rest.copy(foodDate = today.plusDays(1).toString()), consumed = 1000.0))
    }

    @Test fun MP_20_schema_is_complete_non_strict_and_matches_catalog() {
        val schema = Json.parseToJsonElement(File("src/main/assets/planner/propose_meal_plan.json").readText()).jsonObject
        assertEquals("false", schema.getValue("strict").jsonPrimitive.content)
        val input = schema.getValue("input_schema").jsonObject
        assertEquals(setOf("food_date", "scope", "meals", "note"), input.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
        val meal = input.getValue("properties").jsonObject.getValue("meals").jsonObject.getValue("items").jsonObject
        val food = meal.getValue("properties").jsonObject.getValue("items").jsonObject.getValue("items").jsonObject
        val properties = food.getValue("properties").jsonObject
        assertEquals(properties.keys, food.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
        val allergens = properties.getValue("allergens").jsonObject.getValue("items").jsonObject.getValue("enum").jsonArray
        assertEquals(PreferenceCatalog.allergies.keys, allergens.map { it.jsonPrimitive.content }.toSet())
        val digest = Json.parseToJsonElement(File("src/main/assets/planner/get_week_digest.json").readText()).jsonObject
        assertTrue(digest.getValue("input_schema").jsonObject.getValue("properties").jsonObject.isEmpty())
        assertEquals("false", digest.getValue("strict").jsonPrimitive.content)
        assertTrue(MealPlanning.parse("""{"scope":"full_day"}""") is SkillValidation.Invalid)
        assertTrue(MealPlanning.parse(Json.encodeToString(plan)) is SkillValidation.Valid)
    }
}
