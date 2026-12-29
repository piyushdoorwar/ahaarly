package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InMyFoodsTest {
    private val row = FoodEntry("e", "2026-12-29", 0, 0, "lunch", "Invented dal", null, 1.0, "bowl", 160.0, 9.0, 20.0, 4.0,
        null, "{}", "high", null, proposal_message_id = null, created_at = 0, updated_at = 0)

    @Test fun `DX-20 a food is saved by link or by the same name, brand and size`() {
        val saved = listOf(FoodReference("f", MyFood("invented DAL ")))
        assertTrue(row.inMyFoods(saved))
        assertFalse(row.copy(brand = "Invented brand").inMyFoods(saved))
        assertFalse(row.copy(name = "Invented rice").inMyFoods(saved))
        assertTrue(row.copy(name = "Invented rice", my_food_id = "f").inMyFoods(saved))
        assertFalse("a deleted food is not saved", row.copy(name = "Invented rice", my_food_id = "gone").inMyFoods(saved))
    }
}
