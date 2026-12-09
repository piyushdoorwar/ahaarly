package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.permitsLabelValues
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.ui.foods.loggedFoodSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoggedFoodSeedTest {
    private val dal = FoodEntry("entry", "2026-12-09", 10, 0, "lunch", "Dal", null, 250.0,
        "mL", 300.0, 10.0, 30.0, 0.0, 5.0, """{"sodium":200}""", "high", null,
        proposal_message_id = "message", status = "synced", created_at = 10, updated_at = 10)
    private val bowl = MyFood("Dal", portion = 1.0, unit = "bowl", equivalent_amount = 100.0, equivalent_unit = "mL",
        nutrients = mapOf("kcal" to 120.0, "protein_g" to 4.0, "carbs_g" to 12.0, "fat_g" to 0.0,
            "fiber_g" to 2.0, "sodium" to 80.0))

    @Test fun `MF-12 the seed carries every nutrient including zero and the original source text`() {
        val seed = dal.loggedFoodSeed(listOf("Invented 250 mL of dal"), "save-action")
        assertEquals(listOf("Invented 250 mL of dal"), seed.sourceText)
        assertEquals("save-action", seed.actionId)
        assertEquals(250.0, requireNotNull(seed.eaten.equivalent_amount), 0.0)
        assertEquals(0.0, seed.eaten.nutrients.getValue("fat_g"), 0.0)
        assertEquals(bowl.nutrients.keys, seed.eaten.nutrients.keys)
    }

    @Test fun `MF-14 SK-59 scales every logged amount to the reference bowl`() {
        val seed = dal.loggedFoodSeed(emptyList())
        val expected = requireNotNull(seed.expectedValues(bowl))
        bowl.nutrients.forEach { (key, value) -> assertEquals(value, expected.getValue(key), 1e-9) }
        assertTrue(seed.differences(bowl).isEmpty())
        assertTrue(seed.differences(bowl.copy(nutrients = bowl.nutrients + ("kcal" to 121.0))).isEmpty())
        val linked = dal.copy(quantity = 2.0, unit = "bowl").loggedFoodSeed(emptyList(), volume = 250.0)
        assertEquals(120.0, requireNotNull(linked.expectedValues(bowl)).getValue("kcal"), 1e-9)
    }

    @Test fun `SK-59 requires an equivalent and keeps every nutrient`() {
        val pack = dal.copy(quantity = 1.0, unit = "pack").loggedFoodSeed(emptyList())
        assertTrue(pack.problems(bowl).any { it.startsWith("ask the user for the weight or volume") })
        val seed = dal.loggedFoodSeed(emptyList())
        assertEquals(listOf("values.sodium: carry the logged value, scaled"), seed.problems(bowl.copy(nutrients = bowl.nutrients - "sodium")))
    }

    @Test fun `MF-15 SK-59 repeated differences need a reason naming the changed nutrients and a source`() {
        val seed = dal.loggedFoodSeed(listOf("The label has different calories"))
        val fromLabel = bowl.copy(nutrients = bowl.nutrients + ("kcal" to 130.0))
        val differences = seed.differences(fromLabel)
        assertEquals(mapOf("kcal" to 120.0), differences)
        assertFalse(permitsLabelValues(fromLabel, null, differences, "Calories came from the label.", true))
        assertFalse(permitsLabelValues(fromLabel, fromLabel, differences, "Calories came from the label.", false))
        assertFalse(permitsLabelValues(fromLabel, fromLabel, differences, "I read the label.", true))
        assertTrue(permitsLabelValues(fromLabel, fromLabel, differences, "Calories came from the label.", true))
    }
}
