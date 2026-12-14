package com.piyushdoorwar.ahaarly.core.barcode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.piyushdoorwar.ahaarly.core.model.MyFood

class BarcodeTest {
    @Test fun `BC-02 validates retail lengths and preserves canonical leading zeroes`() {
        assertEquals("00000096385074", canonicalBarcode("96385074"))
        assertEquals("00012345600012", canonicalBarcode("012345600012"))
        assertEquals("01234567890128", canonicalBarcode(" 1234567890128 "))
        assertEquals("01234567890128", canonicalBarcode("01234567890128"))
        listOf("", "01234567890129", "00000000", "9638-5074", "９6385074").forEach {
            assertNull(canonicalBarcode(it))
        }
    }

    @Test fun `SC-14 reads catalog nutrient keys in their app units and leaves unlisted nutrients blank`() {
        val code = "01234567890128"
        val product = BarcodeProduct.decode(
            """{"barcode":"$code","product":{"name":"Test oat drink","quantity":"0.25 L","basis":"ml","nutrients":{"kcal":80,"protein_g":3,"carbs_g":10,"fat_g":0,"sodium":120,"unknown":40}},"version":2}""",
            code,
        )
        val food = product.asFood()
        assertEquals(2, product.version)
        assertEquals(code, food.barcode)
        assertEquals("ml", food.unit)
        assertEquals(250.0, food.defaultBarcodeAmount(), 0.0)
        assertEquals(mapOf("kcal" to 80.0, "protein_g" to 3.0, "carbs_g" to 10.0, "fat_g" to 0.0, "sodium" to 120.0), food.nutrients)
        assertThrows(IllegalArgumentException::class.java) {
            BarcodeProduct.decode("""{"barcode":"$code","product":{},"version":1}""", "00000096385074")
        }
    }

    @Test fun `BC-05 scales every value using the reference amount and blocks incomplete food`() {
        val facts = BarcodeProduct.Facts(name = "Test crackers", quantity = "3 × 40 g", basis = "g",
            nutrients = mapOf("kcal" to 200.0, "sodium" to 200.0, "fiber_g" to 3.0))
        val product = BarcodeProduct("00000096385074", facts, 1)
        val food = product.asFood()
        assertEquals(100.0, food.defaultBarcodeAmount(), 0.0)
        assertEquals(3, food.issues().size)
        val scaled = requireNotNull(food.scale(40.0, "g"))
        assertEquals(80.0, scaled.getValue("kcal"), 0.001)
        assertEquals(1.2, scaled.getValue("fiber_g"), 0.001)
        assertEquals(80.0, scaled.getValue("sodium"), 0.001)
        assertTrue(product.copy(product = facts.copy(basis = null)).asFood().nutrients.isEmpty())
    }

    @Test fun `LI-25a approved catalog read evaluates v2 without guessing classification or serving`() {
        val code = "01234567890128"
        val approved = BarcodeProduct.decode(
            """{"barcode":"$code","version":2,"product":{"name":"Drink","basis":"ml","quantity":"600 ml","servingSize":"600 ml","nutritionClassification":"drink","nutritionClassificationEvidence":"Pack states beverage","nutrients":{"sugar":2.5}}}""", code)
        val result = requireNotNull(approved.nutritionInsights())
        assertEquals("LI-2026-2", result.ruleset)
        assertEquals(listOf("high_sugar"), result.labels.map { it.id })
        assertEquals(listOf("low_sugar"), result.suppressed.map { it.id })
        val noEvidence = approved.copy(product = approved.product.copy(nutritionClassificationEvidence = null))
        assertTrue(requireNotNull(noEvidence.nutritionInsights()).labels.isEmpty())
        val noServing = approved.copy(product = approved.product.copy(servingSize = null))
        assertEquals(listOf("low_sugar"), requireNotNull(noServing.nutritionInsights()).labels.map { it.id })
        val oil = approved.copy(product = approved.product.copy(nutritionClassification = "edible_oil_fat"))
        assertTrue(requireNotNull(oil.nutritionInsights()).labels.isEmpty())
        val special = approved.copy(product = approved.product.copy(nutritionClassification = "special_purpose"))
        assertNull(special.nutritionInsights())
    }

    @Test fun `BC-03 a typed code matches a saved food stored under its canonical barcode`() {
        val saved = MyFood(name = "Invented biscuits", barcode = canonicalBarcode("012345678905"))
        assertEquals(saved.barcode, canonicalBarcode("0012345678905"))
        assertEquals(saved.barcode, canonicalBarcode("00012345678905"))
        assertTrue("Barcode" in MyFood(name = "Invented biscuits", barcode = "012345678905").issues())
    }
}
