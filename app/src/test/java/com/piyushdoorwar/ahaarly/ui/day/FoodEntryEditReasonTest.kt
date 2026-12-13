package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodEntryEditReasonTest {
    private val raw = NutrientCatalog.required.associate { it.key to "0" }
    private val parsed = raw.mapValues { 0.0 }

    private fun reason(name: String = "Rice", unit: String = "g", quantity: Boolean = true,
        date: Boolean = true, time: Boolean = true, values: Map<String, String> = raw,
        numbers: Map<String, Double?> = parsed) =
        foodEntryEditReason(name, unit, quantity, date, time, values, numbers)

    @Test fun `CF-02 CF-10 LK-27 zero is valid and unavailable actions explain blockers`() {
        assertNull(reason())
        assertTrue(reason(name = "")!!.contains("name"))
        assertTrue(reason(unit = "")!!.contains("unit"))
        assertTrue(reason(quantity = false)!!.contains("quantity"))
        assertTrue(reason(date = false)!!.contains("date"))
        assertTrue(reason(time = false)!!.contains("time"))
        for (nutrient in NutrientCatalog.required) {
            assertTrue(reason(values = raw - nutrient.key, numbers = parsed - nutrient.key)!!.contains("Zero is allowed"))
        }
        val extra = NutrientCatalog.extras.first()
        assertTrue(reason(values = raw + (extra.key to "-1"))!!.contains("More nutrients"))
        assertNull(reason(values = raw + (extra.key to "")))
    }
}
