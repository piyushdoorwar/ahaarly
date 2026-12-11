package com.piyushdoorwar.ahaarly.core.format

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class NumbersTest {
    @Test
    fun `ND-02 rounds float noise in grams to one decimal`() {
        assertEquals("65.4", Numbers.text(65.39999999999999, "g"))
        assertEquals("65.4 g", Numbers.withUnit(65.39999999999999, "g"))
    }

    @Test
    fun `ND-02 rounds per unit and drops a trailing zero`() {
        assertEquals("1,123", Numbers.text(1122.96, "kcal", Locale.US))
        assertEquals("1,450", Numbers.text(1450.4, "mL", Locale.US))
        assertEquals("1.250,5", Numbers.text(1250.5, "g", Locale.GERMANY))
        assertEquals("27", Numbers.text(27.02, "g"))
        assertEquals("12.5", Numbers.text(12.46, "mg"))
        assertEquals("300", Numbers.text(299.6, "mL"))
        assertEquals("1.33", Numbers.text(1.3333, "cup"))
        assertEquals("2", Numbers.text(2.0, null))
        assertEquals("0", Numbers.text(0.0, "g"))
    }

    @Test
    fun `ND-02 shows tiny positive values as below the precision`() {
        assertEquals("<0.1", Numbers.text(0.04, "mcg"))
        assertEquals("<1", Numbers.text(0.3, "kcal"))
    }

    @Test
    fun `ND-03 totals are summed before rounding`() {
        val parts = listOf(0.04, 0.04, 0.04)
        assertEquals("0.1", Numbers.text(parts.sum(), "g"))
    }

    @Test
    fun `ND-02 grouping and rounding at unit boundaries`() {
        assertEquals("1,000", Numbers.text(999.5, "kcal", Locale.US))
        assertEquals("1.000", Numbers.text(999.5, "mL", Locale.GERMANY))
        assertEquals("1,234.6", Numbers.text(1234.55, "mg", Locale.US))
        assertEquals("0.01", Numbers.text(.005, "cup", Locale.US))
        assertEquals("—", Numbers.text(Double.NaN, "g", Locale.US))
        assertEquals("—", Numbers.text(Double.POSITIVE_INFINITY, "mL", Locale.US))
    }

    @Test
    fun `ND-04 nutrient editor accepts one decimal and rejects extra precision`() {
        for (unit in listOf("g", "mg", "mcg", "µg")) {
            for (input in listOf("12", "12.3", "12,3", ".3", "0", "")) {
                org.junit.Assert.assertTrue("$input $unit", Numbers.validNutrientInput(input, unit))
            }
            for (input in listOf("12.34", "12,34", "-2.0", "1e2")) {
                org.junit.Assert.assertFalse("$input $unit", Numbers.validNutrientInput(input, unit))
            }
        }
        org.junit.Assert.assertTrue(Numbers.validNutrientInput("1.25", "cup"))
    }

    @Test
    fun `ND-04 editable text never carries a marker`() {
        assertEquals("0", Numbers.editable(0.04, "g"))
        assertEquals("65.4", Numbers.editable(65.39999999999999, "g"))
    }

    @Test
    fun `text for Claude keeps one format whatever the phone locale`() {
        val before = Locale.getDefault(Locale.Category.FORMAT)
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.GERMANY)
            assertEquals("1250.5", Numbers.forClaude(1250.5, "g"))
            assertEquals("1450", Numbers.forClaude(1450.4, "mL"))
            assertEquals("<0.1", Numbers.forClaude(0.04, "g"))
            assertEquals("1.250,5", Numbers.text(1250.5, "g"))
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, before)
        }
    }
}
