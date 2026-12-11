package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import org.junit.Assert.*
import org.junit.Test

class ReviewCaptureTest {
    private val values = mapOf("kcal" to 40.0, "protein_g" to 2.0, "carbs_g" to 5.0, "fat_g" to 1.0)
    private val food = MyFood(name = "Example drink", brand = "Example", size = "500 ml", portion = 100.0,
        unit = "ml", nutrients = values, source = MyFoodSource.LABEL_PHOTO)
    private val draft = PackagedSave(food, emptyList())

    @Test fun `PK-11 quantity meal and time do not change the capture`() {
        val edited = draft.afterReview(food.name, food.brand, food.size, emptySet(), 250.0, "ml",
            values.mapValues { it.value * 2.5 }, emptySet())
        assertEquals(draft, edited)
    }

    @Test fun `PK-11 name edit keeps reference nutrition but marks manual`() {
        val edited = draft.afterReview("New name", food.brand, food.size, setOf("name"), 250.0, "ml", values, emptySet())
        assertEquals("New name", edited.food.name)
        assertEquals(values, edited.food.nutrients)
        assertEquals(MyFoodSource.MANUAL, edited.food.source)
        assertTrue(edited.complete)
    }

    @Test fun `PK-11 nutrient edit is normalized to the original reference`() {
        val eaten = values.mapValues { it.value * 2.5 } + ("protein_g" to 10.0)
        val edited = draft.afterReview(food.name, food.brand, food.size, emptySet(), 250.0, "ml", eaten, setOf("protein_g"))
        assertEquals(values + ("protein_g" to 4.0), edited.food.nutrients)
        assertEquals(MyFoodSource.MANUAL, edited.food.source)
        assertTrue(edited.complete)
    }

    @Test fun `PK-11 pack conversion preserves per-100 reference`() {
        val edited = draft.afterReview(food.name, food.brand, food.size, emptySet(), 1.0, "pack",
            values + ("protein_g" to 20.0), setOf("protein_g"))
        assertEquals(4.0, requireNotNull(edited.food.nutrients["protein_g"]), 1e-9)
        assertEquals(100.0, requireNotNull(edited.food.portion), 1e-9)
    }

    @Test fun `PK-10 filling a gap manually does not count as label evidence`() {
        val incomplete = PackagedSave(food.copy(brand = null), listOf("brand"))
        val complete = incomplete.withDetails(incomplete.food.copy(brand = "Example"))
        assertTrue(complete.complete)
        assertEquals(MyFoodSource.MANUAL, complete.food.source)
    }

    @Test fun `PK-11 unknown conversion does not promote untouched estimates`() {
        val partial = PackagedSave(food.copy(nutrients = values - "fat_g"), listOf("per_100.fat_g"))
        val revised = partial.afterReview(food.name, food.brand, food.size, emptySet(), 1.0, "cup",
            values + ("protein_g" to 10.0), setOf("protein_g"))
        assertEquals("cup", revised.food.unit)
        assertFalse("fat_g" in revised.food.nutrients)
        assertFalse(revised.complete)
        assertEquals(MyFoodSource.MANUAL, revised.food.source)
    }

    @Test fun `PK-10 barcode optional and existing facts survive detail entry`() {
        val updated = draft.withDetails(food.copy(barcode = "04006381333931"))
        assertTrue(updated.complete)
        assertEquals(MyFoodSource.LABEL_PHOTO, updated.food.source)
        assertTrue(draft.complete)
    }
}
