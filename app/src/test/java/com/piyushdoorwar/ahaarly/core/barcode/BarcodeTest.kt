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

    @Test fun `BC-04 maps per-100 values including sodium and leaves omitted nutrients blank`() {
        val code = "01234567890128"
        val product = BarcodeProduct.decode(
            """{"barcode":"$code","product":{"name":"Test oat drink","quantity":"0.25 L","basis":"100 mL","nutrients":{"energy-kcal":80,"proteins":3,"carbohydrates":10,"fat":0,"sodium":0.12,"salt":1.5,"unknown":40}},"stale":true}""",
            code,
        )
        val food = product.asFood()
        assertTrue(product.stale)
        assertEquals(code, food.barcode)
        assertEquals("ml", food.unit)
        assertEquals(250.0, food.defaultBarcodeAmount(), 0.0)
        assertEquals(mapOf("kcal" to 80.0, "protein_g" to 3.0, "carbs_g" to 10.0, "fat_g" to 0.0, "sodium" to 120.0), food.nutrients)
        assertThrows(IllegalArgumentException::class.java) {
            BarcodeProduct.decode("""{"barcode":"$code","product":{},"stale":false}""", "00000096385074")
        }
    }

    @Test fun `BC-05 scales every value using the reference amount and blocks incomplete food`() {
        val facts = BarcodeProduct.Facts(name = "Test crackers", quantity = "3 × 40 g", basis = "100 g",
            nutrients = mapOf("energy-kcal" to 200.0, "salt" to 0.5, "fiber" to 3.0))
        val product = BarcodeProduct("00000096385074", facts, false)
        val food = product.asFood()
        assertEquals(100.0, food.defaultBarcodeAmount(), 0.0)
        assertEquals(3, food.issues().size)
        val scaled = requireNotNull(food.scale(40.0, "g"))
        assertEquals(80.0, scaled.getValue("kcal"), 0.001)
        assertEquals(1.2, scaled.getValue("fiber_g"), 0.001)
        assertEquals(80.0, scaled.getValue("sodium"), 0.001)
        assertTrue(product.copy(product = facts.copy(basis = null)).asFood().nutrients.isEmpty())
    }

    @Test fun `BC-03 a typed code matches a saved food stored under its canonical barcode`() {
        val saved = MyFood(name = "Invented biscuits", barcode = canonicalBarcode("012345678905"))
        assertEquals(saved.barcode, canonicalBarcode("0012345678905"))
        assertEquals(saved.barcode, canonicalBarcode("00012345678905"))
        assertTrue("Barcode" in MyFood(name = "Invented biscuits", barcode = "012345678905").issues())
    }
}
