package com.piyushdoorwar.ahaarly.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyFoodTest {
    private val food = MyFood("Invented custard", "Example", portion = 1.0, unit = "cup",
        equivalent_amount = 85.0, equivalent_unit = "g",
        nutrients = mapOf("kcal" to 120.0, "protein_g" to 0.0, "carbs_g" to 24.0, "fat_g" to 3.0, "calcium" to 50.0))

    @Test fun `same meal in cups and grams has identical known nutrients`() {
        val cups = requireNotNull(food.scale(2.0, "cups"))
        assertEquals(cups, food.scale(170.0, "grams"))
        assertEquals(cups, food.scale(0.17, "kg"))
        assertEquals(240.0, cups.getValue("kcal"), 0.0)
        assertEquals(0.0, cups.getValue("protein_g"), 0.0)
        assertEquals(100.0, cups.getValue("calcium"), 0.0)
        assertFalse("fiber_g" in cups)
        assertNull(food.scale(170.0, "ml"))
        assertNull(food.scale(1.0, "bowl"))
        assertNull(food.scale(Double.NaN, "cup"))
    }

    @Test fun `required values accept zero and optional values can be absent`() {
        assertTrue(food.issues().isEmpty())
        assertTrue("Protein" in food.copy(nutrients = food.nutrients - "protein_g").issues())
        assertTrue("Calcium" in food.copy(nutrients = food.nutrients + ("calcium" to -1.0)).issues())
        assertTrue(food.copy(equivalent_unit = "bowl").issues().isNotEmpty())
    }

    @Test fun `SK-25 offers the missing measure and uses the equivalent for future scaling`() {
        val withoutEquivalent = food.copy(equivalent_amount = null, equivalent_unit = null)
        assertNull(withoutEquivalent.scale(170.0, "g"))
        assertEquals(ServingMeasure.WEIGHT, withoutEquivalent.missingEquivalentFor("grams"))
        assertEquals(ServingMeasure.VOLUME, withoutEquivalent.missingEquivalentFor("mL"))
        assertNull(withoutEquivalent.missingEquivalentFor("bowls"))
        assertNull(food.missingEquivalentFor("kg"))
        assertEquals(withoutEquivalent.scale(2.0, "cups"), food.scale(170.0, "g"))
        assertEquals(ServingMeasure.VOLUME, food.missingEquivalentFor("mL"))
    }

    @Test fun `SK-26 an ambiguous saved food returns refs and labels even if Claude guessed a ref`() {
        val regular = FoodReference("regular-a", food.copy(size = "Regular"))
        val big = FoodReference("large-001", food.copy(brand = "Example Two", size = "Large"))
        val variants = listOf(regular, big)
        val user = listOf(SavedFoodEvidence("I had invented custard"))
        val problem = requireNotNull(savedFoodSelectionProblem("Invented custard", big.id, variants, user))
        assertTrue(problem.startsWith("ambiguous; ask which saved food with ask_choice"))
        assertTrue("regular- | Invented custard · Example · Regular | saved per 1 cup" in problem)
        assertTrue("large-00 | Invented custard · Example Two · Large | saved per 1 cup" in problem)
        assertTrue(savedFoodSelectionProblem("Invented custard", null, variants, user) != null)
        assertNull(savedFoodSelectionProblem("Invented custard", null, variants,
            user + SavedFoodEvidence("Just use a fresh estimate")))
    }

    @Test fun `SK-26 a selected variant holds and a later explicit size overrides it`() {
        val regular = FoodReference("regular-a", food.copy(size = "Regular"))
        val big = FoodReference("large-001", food.copy(size = "Large"))
        val variants = listOf(regular, big)
        val history = listOf(SavedFoodEvidence("I had invented custard"), SavedFoodEvidence("Large", listOf("large-00")))
        val repeat = history + SavedFoodEvidence("I had another invented custard")
        assertNull(savedFoodSelectionProblem("Invented custard", big.id, variants, repeat))
        assertEquals("use large-00 for Invented custard · Example · Large; the user identified this saved food",
            savedFoodSelectionProblem("Invented custard", regular.id, variants, repeat))
        assertNull(savedFoodSelectionProblem("Invented custard", regular.id, variants,
            history + SavedFoodEvidence("I had the regular invented custard this time")))
        assertTrue(requireNotNull(savedFoodSelectionProblem("Invented custard", regular.id, variants,
            history + SavedFoodEvidence("I had the other one"))).startsWith("ambiguous"))
    }

    @Test fun `SK-26 the amount consumed is not proof of a package size`() {
        val small = FoodReference("small-001", food.copy(size = "250 mL"))
        val large = FoodReference("large-001", food.copy(size = "500 mL"))
        val variants = listOf(small, large)
        assertTrue(requireNotNull(savedFoodSelectionProblem("Invented custard", small.id, variants,
            listOf(SavedFoodEvidence("I had 250 mL invented custard")))).startsWith("ambiguous"))
        assertNull(savedFoodSelectionProblem("Invented custard", small.id, variants,
            listOf(SavedFoodEvidence("I had a 250ml pack of invented custard"))))
        assertNull(savedFoodSelectionProblem("Invented custard", small.id, variants,
            listOf(SavedFoodEvidence("I had invented custard"), SavedFoodEvidence("It was the 250 ml pack"))))
    }

    @Test fun `SK-26 remembers a relevant variant beyond the replay window`() {
        val regular = FoodReference("regular-a", food.copy(size = "Regular"))
        val big = FoodReference("large-001", food.copy(brand = "Example Two", size = "Large"))
        val variants = listOf(regular, big)
        val earlier = listOf(SavedFoodEvidence("Large", listOf("large-00")))
        val recent = listOf(SavedFoodEvidence("I had another invented custard"))
        assertEquals(listOf("large-00 | Invented custard · Example Two · Large | saved per 1 cup"),
            rememberedSavedFoodContext(variants, earlier, recent))
        assertTrue(rememberedSavedFoodContext(variants, earlier, listOf(SavedFoodEvidence("I drank tea"))).isEmpty())
        assertTrue(rememberedSavedFoodContext(variants, earlier,
            listOf(SavedFoodEvidence("I had the regular invented custard"))).isEmpty())
        assertNull(savedFoodSelectionProblem("Invented custard", big.id, variants,
            listOf(SavedFoodEvidence("I had Example Two invented custard"))))
    }

    @Test fun `small libraries have a stable prefix while large libraries match aliases and brands`() {
        val matches = listOf(FoodReference("b", food), FoodReference("a", food.copy(brand = "Other")))
        assertEquals(listOf("a", "b"), MyFoodMatcher.matches(matches, "today").map { it.id })
        val library = (1..41).map { FoodReference("other-$it", MyFood("Dummy $it")) } +
            FoodReference("one", food.copy(aliases = listOf("Café cream")))
        assertEquals(listOf("one"), MyFoodMatcher.matches(library, "I had the Cafe cream from Example").map { it.id })
    }

    @Test fun `spec 13 every catalog nutrient except calories appears once on the label`() {
        val shown = NutrientCatalog.labelMain.map { it.nutrient.key } + NutrientCatalog.labelRest.map { it.key }
        org.junit.Assert.assertEquals(NutrientCatalog.all.map { it.key }.filter { it != "kcal" }.sorted(), shown.sorted())
    }

    @Test fun `spec 13 macro split uses 4, 4 and 9 kcal per gram`() {
        val split = macroSplit(mapOf("protein_g" to 10.0, "carbs_g" to 10.0, "fat_g" to 0.0))
        org.junit.Assert.assertEquals(listOf(40.0, 40.0, 0.0), split.map { it.kcal })
        org.junit.Assert.assertEquals(0.5, split[0].share, 1e-9)
        org.junit.Assert.assertEquals(0.0, macroSplit(emptyMap()).sumOf { it.share }, 0.0)
    }

    @Test fun `saved food review distinguishes a zero from a removed value`() {
        val proposed = food.copy(
            nutrients = food.nutrients - "calcium" + ("fiber_g" to 0.0) + ("protein_g" to 4.0),
        )
        val review = compareFood(food, proposed)
        assertEquals(
            setOf(
                FoodChange("Protein", "0 g", "4 g"),
                FoodChange("Fibre", null, "0 g"),
                FoodChange("Calcium", "50 mg", null),
            ),
            review.fields.toSet(),
        )
        assertFalse(review.checkServing)
    }

    @Test fun `saved food review flags a portion change without nutrition changes`() {
        val proposed = food.copy(portion = 2.0)
        assertEquals(FoodChanges(listOf(FoodChange("Serving size", "1 cup", "2 cup")), true),
            compareFood(food, proposed))
        assertFalse(compareFood(food, proposed.copy(nutrients = food.nutrients + ("kcal" to 240.0))).checkServing)
        assertEquals(emptyList<FoodChange>(), compareFood(food, food).fields)
    }

    @Test fun `HX-05 About me sends only what is set`() {
        org.junit.Assert.assertEquals("", AboutMe().promptText())
        org.junit.Assert.assertEquals("Goal: lose weight\nDaily protein target: 90 g\nNotes: vegetarian",
            AboutMe(goal = "lose", proteinTarget = 90, notes = " vegetarian ").promptText())
    }
}
