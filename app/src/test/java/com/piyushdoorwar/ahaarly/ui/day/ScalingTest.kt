package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
import org.junit.Test

class ScalingTest {
    @Test fun `CF-19 a changed quantity or unit drops the note and putting it back keeps it`() {
        val note = "Assumed 2 medium rotis"
        assertEquals(null, noteAfterEdit(note, 2.0, "piece", 3.0, "piece"))
        assertEquals(null, noteAfterEdit(note, 2.0, "piece", 2.0, "g"))
        assertEquals(note, noteAfterEdit(note, 2.0, "piece", 2.0, " piece "))
        assertEquals(null, noteAfterEdit(null, 2.0, "piece", 2.0, "piece"))
    }

    @Test fun `CF-03 changing quantity scales unchanged nutrients and keeps manual input`() {
        val original = mapOf("kcal" to 100.0, "protein_g" to 3.0, "sodium" to 20.0)
        val edited = mapOf("kcal" to 100.0, "protein_g" to 9.0)
        assertEquals(mapOf("kcal" to 150.0, "protein_g" to 9.0), scaleValues(original, edited, 2.0, 3.0, true))
        assertEquals(edited, scaleValues(original, edited, 2.0, 3.0, false))
    }

    @Test fun `CF-16 every nutrient scales from the opened values, so 2x and then a half is a half`() {
        val original = mapOf("kcal" to 162.75, "protein_g" to 4.5, "fat_g" to 0.0, "sodium" to 120.0)
        val at = { chip: Double -> scaleValues(original, original, 1.5, 1.5 * chip, true) }
        assertEquals(original.mapValues { it.value * 2 }, at(2.0))
        assertEquals(original.mapValues { it.value / 2 }, at(0.5))
        assertEquals(0.0, at(1.5).getValue("fat_g"), 0.0)
    }

    @Test fun `CF-03 a value shown rounded still scales and is not saved rounded`() {
        val original = mapOf("kcal" to 162.75, "protein_g" to 3.27, "fat_g" to 0.0, "carbs_g" to 20.0)
        val texts = mapOf("kcal" to "163", "protein_g" to "3.3", "fat_g" to "0", "carbs_g" to "25")
        val values = editedValues(original, texts, texts.mapValues { it.value.toDouble() })
        assertEquals(mapOf("kcal" to 162.75, "protein_g" to 3.27, "fat_g" to 0.0, "carbs_g" to 25.0), values)
        assertEquals(mapOf("kcal" to 325.5, "protein_g" to 6.54, "fat_g" to 0.0, "carbs_g" to 25.0),
            scaleValues(original, values, 1.0, 2.0, true))
        assertEquals(values, scaleValues(original, values, 1.0, 1.0, true))
        assertEquals(emptyMap<String, Double>(), editedValues(original, mapOf("kcal" to ""), mapOf("kcal" to null)))
    }
}
