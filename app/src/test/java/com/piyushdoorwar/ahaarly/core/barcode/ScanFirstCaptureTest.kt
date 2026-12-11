package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.*
import org.junit.Test

class ScanFirstCaptureTest {
    private val code = "04006381333931"
    private val other = "05901234123457"

    @Test fun `PK-12 scanned code is canonical and fixed`() {
        val seed = ScanFirstCapture.from("4006381333931", catalogMiss = true)
        assertEquals(Captured(code, CaptureSource.SCAN), seed.barcode)
        assertTrue(requireNotNull(seed.barcode).source.fixed)
        assertTrue(seed.catalogMiss)
    }

    @Test fun `PK-12 known barcode is never requested or returned by Claude`() {
        val seed = ScanFirstCapture.from(code, catalogMiss = true)
        assertTrue(seed.context().contains("Do not ask for it"))
        assertTrue(seed.context().contains("confirmed that this barcode has no product row"))
        assertFalse(seed.context().contains(code))
        assertEquals(code, seed.applyTo(MyFood(barcode = other)).barcode)
        assertEquals(code, seed.applyTo(MyFood()).barcode)
    }

    @Test fun `PK-12 Add food without a barcode remains optional`() {
        val seed = ScanFirstCapture.from(null)
        assertEquals(null, seed.barcode)
        assertTrue(seed.context().contains("optional for saving"))
        assertEquals(null, seed.applyTo(MyFood(barcode = code)).barcode)
    }

    @Test fun `PK-12 invalid barcode cannot become a fixed fact or catalog miss`() {
        val seed = ScanFirstCapture.from("4006381333932", catalogMiss = true)
        assertEquals(null, seed.barcode)
        assertFalse(seed.catalogMiss)
        assertEquals(null, seed.applyTo(MyFood(barcode = code)).barcode)
    }

    @Test fun `PK-12 unavailable catalog is not a confirmed miss`() {
        val seed = ScanFirstCapture.from(code, catalogMiss = false)
        assertFalse(seed.catalogMiss)
        assertTrue(seed.context().contains("No catalog miss is established"))
        assertFalse(seed.context().contains("confirmed that this barcode has no product row"))
    }

    @Test fun `PK-12 preserving saved identity leaves all product facts unchanged`() {
        val seed = ScanFirstCapture.from(code, source = CaptureSource.MY_FOODS)
        val candidate = MyFood(name = "Invented milk", brand = "Example", portion = 100.0,
            unit = "ml", nutrients = mapOf("kcal" to 50.0), barcode = other)
        assertEquals(Captured(code, CaptureSource.MY_FOODS), seed.barcode)
        assertEquals(candidate.copy(barcode = code), seed.applyTo(candidate))
    }
}
