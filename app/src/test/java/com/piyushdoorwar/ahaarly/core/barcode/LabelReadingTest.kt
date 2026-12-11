package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.*
import org.junit.Test

class LabelReadingTest {
    private val label = """
        Nutrition per 100 ml
        Energy 60 kcal
        Protein 3 g
        Total carbohydrate 8 g
        Total fat 2 g
        Total sugar 5 g
        Added sugar 2 g
        Sodium 0.05 g
        Serving size 200 ml
        Net volume 500 ml
    """.trimIndent()

    @Test fun `LR-03 reads explicit per-100 and converts units`() {
        val result = LabelRules.read(label)
        assertTrue(result.accepted)
        val capture = requireNotNull(result.capture)
        assertEquals(CaptureBasis.ML, capture.basis?.value)
        assertEquals(5.0, requireNotNull(capture.per100["sugar"]).value, 1e-9)
        assertEquals(50.0, requireNotNull(capture.per100["sodium"]).value, 1e-9)
        assertEquals("500 ml", capture.packSize?.value)
        assertEquals(null, capture.barcode)
        assertEquals(null, capture.name)
    }

    @Test fun `LR-04 rejects multiple columns and missing macros`() {
        assertFalse(LabelRules.read(label.replace("60 kcal", "60 kcal 120 kcal")).accepted)
        assertFalse(LabelRules.read(label.replace("per 100 ml", "per 100 ml per serving")).accepted)
        assertFalse(LabelRules.read(label.replace("Total fat 2 g", "")).accepted)
        assertFalse(LabelRules.read(label.replace("60 kcal", "300 kcal")).accepted)
        assertFalse(LabelRules.read(label.replace("Protein 3 g", "Protein 3")).accepted)
    }

    @Test fun `LR-02 non-label text is not a nutrition table`() {
        assertFalse(LabelRules.read("Menu\nRice 100 g\nEnergy drink 20 rupees").isLabel)
    }

    @Test fun `LR-03 converts kilojoules and Devanagari digits`() {
        val reading = LabelRules.read(label.replace("60 kcal", "251.04 kJ").replace("Protein 3 g", "प्रोटीन ३ g"))
        assertTrue(reading.accepted)
        assertEquals(60.0, requireNotNull(reading.capture?.per100?.get("kcal")).value, 1e-9)
    }

    @Test fun `PK-13 prefills serving nutrition and does not replace fixed identity`() {
        val result = requireNotNull(LabelRules.read(label).capture)
        val food = requireNotNull(result.prefillFood(MyFood(name = "Invented milk", brand = "Example", barcode = "04006381333931")))
        assertEquals("Invented milk", food.name)
        assertEquals("Example", food.brand)
        assertEquals("04006381333931", food.barcode)
        assertEquals("serving", food.unit)
        assertEquals(120.0, food.nutrients.getValue("kcal"), 1e-9)
    }

    @Test fun `PK-13 refuses conflicting known nutrition and pack size`() {
        val result = requireNotNull(LabelRules.read(label).capture)
        assertEquals(null, result.prefillFood(MyFood(portion = 100.0, unit = "ml", nutrients = mapOf("kcal" to 100.0))))
        assertEquals(null, result.prefillFood(MyFood(size = "250 ml")))
    }
}
