package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import org.junit.Assert.*
import org.junit.Test

class BarcodeNudgesTest {
    private val food = MyFood(name = "Invented oats", brand = "Fixture Mills", size = "500 g",
        portion = 100.0, unit = "g", source = MyFoodSource.LABEL_PHOTO,
        nutrients = mapOf("kcal" to 380.0, "protein_g" to 12.0, "carbs_g" to 65.0, "fat_g" to 8.0))
    private val code = requireNotNull(canonicalBarcode("1234567890128"))

    @Test fun `SC-19 dismissed identity is stable across portions and distinct across variants`() {
        val key = requireNotNull(BarcodeNudges.key(food))
        assertEquals(key, BarcodeNudges.key(food.copy(name = " INVENTED OATS ", size = "500g", portion = 40.0)))
        assertFalse(BarcodeNudges.eligible(food.copy(portion = 40.0), false, setOf(key), emptyList()))
        assertTrue(BarcodeNudges.eligible(food.copy(size = "1 kg"), false, setOf(key), emptyList()))
        assertTrue(BarcodeNudges.eligible(food.copy(brand = "Other"), false, setOf(key), emptyList()))
    }

    @Test fun `SC-19 only eligible label foods or identified packaged day entries receive nudges`() {
        assertTrue(BarcodeNudges.eligible(food, false, emptySet(), emptyList()))
        assertFalse(BarcodeNudges.eligible(food.copy(source = MyFoodSource.AI_ESTIMATE), false, emptySet(), emptyList()))
        assertTrue(BarcodeNudges.eligible(food.copy(source = MyFoodSource.UNKNOWN), true, emptySet(), emptyList()))
        assertFalse(BarcodeNudges.eligible(food.copy(size = null), true, emptySet(), emptyList()))
        assertFalse(BarcodeNudges.eligible(food.copy(barcode = code), false, emptySet(), emptyList()))
        assertFalse(BarcodeNudges.eligible(food, true, emptySet(), listOf(food.copy(barcode = code))))
    }

    @Test fun `SC-19 attachment preserves values and rejects duplicate invalid or already attached codes`() {
        val attached = requireNotNull(BarcodeNudges.attach(food, code, false))
        assertEquals(food, attached.copy(barcode = null))
        assertNull(BarcodeNudges.attach(food, code, true))
        assertNull(BarcodeNudges.attach(food, "invalid", false))
        assertNull(BarcodeNudges.attach(attached, code, false))
        // MF-23: change needs a food that has a code, and keeps every other field.
        assertNull(BarcodeNudges.change(food, code))
        assertNull(BarcodeNudges.change(attached, "invalid"))
        assertEquals(attached, BarcodeNudges.change(attached.copy(barcode = "00000000000000"), code))
        assertNull(CatalogDraftSubmission.fromLabel(attached, code, LabelBarcodeMatch.MISMATCH, "fixture"))
        assertNull(CatalogDraftSubmission.fromLabel(attached.copy(source = MyFoodSource.AI_ESTIMATE),
            code, LabelBarcodeMatch.MATCHED, "fixture"))
    }
}
