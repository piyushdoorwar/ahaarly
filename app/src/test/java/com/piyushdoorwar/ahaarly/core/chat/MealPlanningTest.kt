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
        target: Int? = 2000, consumed: Double? = null, sex: String? = null) =
        MealPlanning.validate(value, today, today, preferences, target, sex, consumed)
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

    @Test fun `MP-10b today's targets are named before anything is logged`() {
        assertTrue("Today's targets: 2000 kcal, 100 g protein." in weekDigest(today, emptyList(), { targets }, false).text())
        assertTrue("Today's targets" !in weekDigest(today, emptyList(), { DailyTargets() }, false).text())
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

    @Test fun MP_31_MP_32_the_floor_follows_my_sex_and_wins_over_a_lower_target() {
        for ((sex, floor) in listOf("female" to 1200.0, "male" to 1500.0, null to 1200.0, "other" to 1200.0)) {
            for (target in listOf(null, 1100, 1600)) assertEquals("$sex $target", floor, MealPlanning.floor(target, sex), 0.01)
            bad(checked(changed(item.copy(calories = floor - 1)), target = 1300, sex = sex))
            assertTrue(checked(changed(item.copy(calories = floor)), target = 1300, sex = sex) is SkillValidation.Valid)
            assertEquals(2000.0, MealPlanning.floor(2500, sex), 0.01)
        }
    }

    @Test fun MP_31_MP_32_floor_and_rest_of_day_use_known_energy() {
        assertEquals(1500.0, MealPlanning.floor(2000, null), 0.01)
        assertEquals(1200.0, MealPlanning.floor(null, null), 0.01)
        bad(checked(changed(item.copy(calories = 1499.0))))
        bad(checked(changed(item.copy(calories = 1199.0)), target = null))
        val rest = changed(item.copy(calories = 500.0)).copy(scope = "rest_of_day")
        bad(checked(rest, consumed = null))
        bad(checked(rest, consumed = 999.0))
        assertTrue(checked(rest, consumed = 1000.0) is SkillValidation.Valid)
        bad(checked(rest.copy(foodDate = today.plusDays(1).toString()), consumed = 1000.0))
    }

    @Test fun MP_21a_unknown_hard_restrictions_block_but_unknown_soft_preferences_do_not() {
        bad(checked(preferences = FoodPreferences(addOns = setOf("future_restriction"))))
        bad(checked(preferences = FoodPreferences(diet = "future_diet")))
        bad(checked(preferences = FoodPreferences(allergies = setOf("other"))))
        assertTrue(checked(preferences = FoodPreferences(focus = setOf("future_focus"),
            cuisines = setOf("future_cuisine"))) is SkillValidation.Valid)
    }

    @Test fun MP_21a_reads_the_spec_45_allergen_words_and_their_exceptions() {
        listOf("Kaju curry" to "tree_nuts", "Chaas" to "milk", "Moongphali chikki" to "peanuts", "Atta laddoo" to "gluten",
            "Suji upma" to "gluten", "Calamari rings" to "molluscs", "Sarson saag" to "mustard", "दही चावल" to "milk",
            "2 rotis with dal" to "gluten").forEach { (name, allergen) ->
            bad(checked(changed(item.copy(name = name)), FoodPreferences(allergies = setOf(allergen))))
        }
        listOf("Water chestnut stir-fry" to "tree_nuts", "Coconut milk stew" to "milk", "Jowar roti" to "gluten",
            "Eggplant curry" to "egg", "Kaju curry" to "gluten").forEach { (name, allergen) ->
            assertTrue(name, checked(changed(item.copy(name = name)), FoodPreferences(allergies = setOf(allergen))) is SkillValidation.Valid)
        }
        val gluten = FoodPreferences(allergies = setOf("gluten"))
        assertTrue(checked(changed(item.copy(name = "Jowar roti", portion = "2 rotis")), gluten) is SkillValidation.Valid)
        listOf("Jowar roti" to "2 rotis, wheat atta", "Jowar roti" to "1 roti and 1 naan", "Rice and dal" to "2 rotis",
            "Rice and roti" to "2 rotis").forEach { (name, portion) ->
            bad(checked(changed(item.copy(name = name, portion = portion)), gluten))
        }
        val others = FoodPreferences(allergies = setOf("other"), otherAllergy = "kiwi, banana")
        bad(checked(changed(item.copy(name = "Banana shake")), others))
        assertTrue(checked(changed(item.copy(name = "Plain rice")), others) is SkillValidation.Valid)
    }

    @Test fun MP_21a_cross_checks_animal_tags_and_missing_allergen_tags() {
        val cases = mapOf("dairy" to "milk", "egg" to "egg", "fish" to "fish", "shellfish" to "shellfish")
        cases.forEach { (animal, allergen) ->
            bad(checked(changed(item.copy(animalProducts = listOf(animal))), FoodPreferences(allergies = setOf(allergen))))
        }
        bad(checked(changed(item.copy(animalProducts = listOf("shellfish"))),
            FoodPreferences(allergies = setOf("molluscs"))))
        listOf("Whey shake" to "milk", "Pistachio rice" to "tree_nuts", "Mustard dressing" to "mustard",
            "Celery soup" to "celery", "Lupin flour" to "lupin", "Maida bread" to "gluten",
            "Tofu stir-fry" to "soy", "Tahini dip" to "sesame", "Sulphites" to "sulphites",
            "Oyster soup" to "molluscs").forEach { (name, allergen) ->
            bad(checked(changed(item.copy(name = name)), FoodPreferences(allergies = setOf(allergen))))
        }
        bad(checked(changed(item.copy(portion = "1 bowl with peanuts")), FoodPreferences(allergies = setOf("peanuts"))))
        bad(checked(changed(item.copy(name = "ＰＥＡＮＵＴ chutney")), FoodPreferences(allergies = setOf("peanuts"))))
        bad(checked(changed(item.copy(name = "Kiwi bowl")), FoodPreferences(allergies = setOf("other"), otherAllergy = "kiwi")))
        assertTrue(checked(changed(item.copy(name = "Plain rice")), FoodPreferences(allergies = setOf("milk"))) is SkillValidation.Valid)
    }

    @Test fun MP_21a_halal_rejects_obvious_conflicts_and_requires_explicit_meat_option() {
        val halal = FoodPreferences(addOns = setOf("halal"))
        listOf("Pork rice", "Halal bacon", "Wine sauce", "Gelatin dessert", "Chicken curry",
            "Non-halal chicken", "Not halal beef").forEach { name ->
            bad(checked(changed(item.copy(name = name)), halal))
        }
        bad(checked(changed(item.copy(animalProducts = listOf("meat"))), halal))
        assertTrue(checked(changed(item.copy(name = "Halal chicken curry", animalProducts = listOf("poultry"))), halal)
            is SkillValidation.Valid)
        assertTrue(checked(preferences = halal) is SkillValidation.Valid)
        bad(checked(changed(item.copy(name = "Halal chicken curry")), halal.copy(diet = "vegan")))
        bad(checked(changed(item.copy(name = "Halal beef curry")), halal.copy(addOns = setOf("halal", "no_beef"))))
    }

    @Test fun MP_10a_unreadable_enabled_source_is_partial_even_when_local_values_are_present() {
        val rows = (0L..3L).map { offset ->
            DigestFood(today.minusDays(offset), "Dal", mapOf("kcal" to 2400.0, "protein_g" to 100.0))
        }
        val partial = weekDigest(today, rows, { targets }, false, "Permission unavailable", sourceComplete = false)
        assertEquals(2400.0, requireNotNull(partial.days.last().total("kcal")), 0.01)
        assertNull(partial.todayEnergy)
        assertNull(partial.todayProtein)
        assertNull(partial.average("kcal"))
        assertNull(partial.average("protein_g"))
        assertNull(partial.threeDayNet)
        assertTrue(partial.text().contains("2400 partial"))
        assertTrue(partial.text().contains("Today so far: unknown"))
        assertTrue(partial.text().contains("Permission unavailable"))
        val intentionallyLocal = weekDigest(today, rows, { targets }, false, "Other-app source disabled")
        assertEquals(2400.0, requireNotNull(intentionallyLocal.todayEnergy), 0.01)
        assertEquals(100.0, requireNotNull(intentionallyLocal.todayProtein), 0.01)
        assertEquals(1200.0, requireNotNull(intentionallyLocal.threeDayNet), 0.01)
    }

    @Test fun MP_10_MP_30_missing_recent_day_or_target_prevents_three_day_surplus() {
        val rows = listOf(1L, 3L, 4L).map {
            DigestFood(today.minusDays(it), "Dal", mapOf("kcal" to 2600.0))
        }
        assertNull(weekDigest(today, rows, { targets }, false).threeDayNet)
        val consecutive = (1L..3L).map { DigestFood(today.minusDays(it), "Dal", mapOf("kcal" to 2600.0)) }
        assertNull(weekDigest(today, consecutive, { if (it == today.minusDays(2)) DailyTargets() else targets }, false).threeDayNet)
    }

    @Test fun MP_21a_MP_31_rejects_nonfinite_aggregates_and_keeps_floor_for_invalid_targets() {
        val hugeProtein = item.copy(protein = Double.MAX_VALUE)
        val hugeEnergy = item.copy(calories = Double.MAX_VALUE)
        fun two(value: PlannedItem) = plan.copy(meals = listOf(plan.meals.single().copy(items = listOf(value, value))))
        bad(checked(two(hugeProtein)))
        bad(checked(two(hugeEnergy)))
        bad(checked(changed(hugeEnergy).copy(scope = "rest_of_day"), consumed = Double.MAX_VALUE))
        assertEquals(1200.0, MealPlanning.floor(Int.MIN_VALUE, null), 0.01)
        bad(checked(changed(item.copy(calories = 1199.0)), target = Int.MIN_VALUE))
    }

    @Test fun MP_10a_corrupt_large_history_does_not_truncate_dates_or_footer() {
        val rows = (0L..7L).map { DigestFood(today.minusDays(it), "Dish " + "x".repeat(90),
            mapOf("kcal" to Double.MAX_VALUE, "protein_g" to Double.MAX_VALUE, "fiber_g" to Double.MAX_VALUE)) }
        val digest = weekDigest(today, rows, { targets }, true)
        assertNull(digest.threeDayNet)
        assertTrue(digest.text().length <= 2000)
        (0L..7L).forEach { assertTrue(digest.text().contains(today.minusDays(it).toString())) }
        assertTrue(digest.text().contains("Today so far:"))
        assertFalse(digest.text().contains("Infinity"))
    }

    @Test fun MP_20_schema_is_complete_non_strict_and_matches_catalog() {
        val schema = Json.parseToJsonElement(File("src/main/assets/planner_meal_plan.json").readText()).jsonObject
        assertEquals("false", schema.getValue("strict").jsonPrimitive.content)
        val input = schema.getValue("input_schema").jsonObject
        assertEquals(setOf("meals", "note", "skipped_meals", "asked_off_target"), input.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
        val meal = input.getValue("properties").jsonObject.getValue("meals").jsonObject.getValue("items").jsonObject
        val food = meal.getValue("properties").jsonObject.getValue("items").jsonObject.getValue("items").jsonObject
        val properties = food.getValue("properties").jsonObject
        assertEquals(properties.keys, food.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
        val allergens = properties.getValue("allergens").jsonObject.getValue("items").jsonObject.getValue("enum").jsonArray
        assertEquals(PreferenceCatalog.allergies.keys, allergens.map { it.jsonPrimitive.content }.toSet())
        val digest = Json.parseToJsonElement(File("src/main/assets/get_week_digest.json").readText()).jsonObject
        assertTrue(digest.getValue("input_schema").jsonObject.getValue("properties").jsonObject.isEmpty())
        assertEquals("false", digest.getValue("strict").jsonPrimitive.content)
        assertTrue(MealPlanning.parse("""{"scope":"full_day"}""") is SkillValidation.Invalid)
        assertTrue(MealPlanning.parse(Json.encodeToString(plan)) is SkillValidation.Valid)
    }
}
