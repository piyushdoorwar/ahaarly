package com.piyushdoorwar.ahaarly.core.insight

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import org.junit.Assert.*
import org.junit.Test

class FoodInsightInputTest {
    private val drink = MyFood(name = "Invented drink", barcode = "01234567890128", source = MyFoodSource.LABEL_PHOTO,
        portion = 100.0, unit = "ml", size = "300 ml", nutrients = mapOf("sugar" to 11.0, "kcal" to 44.0))

    @Test fun LI_01_known_AI_estimate_never_becomes_label_data() {
        val estimate = drink.copy(source = MyFoodSource.AI_ESTIMATE)
        assertNull(foodInsightInput(estimate))
        assertNull(foodInsightInput(estimate, capture = true, catalog = true))
        assertNull(foodInsightInput(drink.copy(barcode = null)))
        assertNotNull(foodInsightInput(drink.copy(barcode = null), capture = true))
    }

    @Test fun LI_06_only_printed_serving_can_trigger_portion_rule() {
        assertTrue(LabelInsights.evaluate(foodInsightInput(drink)!!)!!.labels.isEmpty())
        val label = LabelInsights.evaluate(foodInsightInput(drink, catalog = true, printedServing = 300.0)!!)!!.labels.single()
        assertEquals("portion", label.rule)
        assertEquals(33.0, label.value, 0.000001)
        val serving = drink.copy(portion = 1.0, unit = "serving", equivalent_amount = 300.0, equivalent_unit = "ml",
            nutrients = mapOf("sugar" to 33.0, "kcal" to 132.0))
        assertNull(foodInsightInput(serving))
        assertEquals("portion", LabelInsights.evaluate(foodInsightInput(serving, capture = true)!!)!!.labels.single().rule)
        assertTrue(LabelInsights.evaluate(foodInsightInput(serving.copy(unit = "pack"), capture = true)!!)!!.labels.isEmpty())
    }

    @Test fun LI_02_saved_reference_is_scaled_not_logged_amount() {
        val small = drink.copy(portion = 50.0, unit = "g", nutrients = mapOf("sugar" to 15.0))
        val label = LabelInsights.evaluate(foodInsightInput(small)!!)!!.labels.single()
        assertEquals(30.0, label.value, 0.000001)
        assertEquals("per_100", label.rule)
    }
}
