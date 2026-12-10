package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import org.junit.Assert.*
import org.junit.Test

class ProductCaptureTest {
    private fun <T> label(value: T) = Captured(value, CaptureSource.CLAUDE_IMAGE)
    private val facts = NutrientCatalog.required.associate { it.key to label(10.0) }
    private val code = requireNotNull(ProductCapture.decodedBarcode("4006381333931", CaptureSource.SCAN))
    private val full = ProductCapture(barcode = code, name = label("Example drink"), brand = label("Example"),
        packSize = label("0.5 L"), basis = label(CaptureBasis.ML), per100 = facts)

    @Test fun `PK-01 preserves canonical barcode and individual field provenance`() {
        assertEquals("04006381333931", full.barcode?.value)
        assertEquals(CaptureSource.SCAN, full.barcode?.source)
        assertEquals(CaptureSource.CLAUDE_IMAGE, full.per100.getValue("kcal").source)
        assertNull(ProductCapture.decodedBarcode("4006381333932", CaptureSource.SCAN))
        assertEquals("photo_barcode", CaptureSource.PHOTO_BARCODE.key)
    }

    @Test fun `PK-02 fixed fields survive conflicts and new fields fill gaps`() {
        val fixed = ProductCapture(barcode = code, name = Captured("Original", CaptureSource.CATALOG),
            per100 = mapOf("kcal" to Captured(20.0, CaptureSource.USER)))
        val result = fixed.merge(full)
        assertEquals(fixed.name, result.capture.name)
        assertEquals(code, result.capture.barcode)
        assertEquals(fixed.per100["kcal"], result.capture.per100["kcal"])
        assertEquals(full.brand, result.capture.brand)
        assertEquals(setOf("name", "per_100.kcal"), result.conflicts.map { it.field }.toSet())
        assertEquals(full.name, result.conflicts.first { it.field == "name" }.incoming)
    }

    @Test fun `PK-02 different barcode never contaminates the original pack`() {
        val other = requireNotNull(ProductCapture.decodedBarcode("5901234123457", CaptureSource.PHOTO_BARCODE))
        val result = full.merge(ProductCapture(barcode = other, brand = label("Other brand")))
        assertEquals(full, result.capture)
        assertEquals(listOf("barcode"), result.conflicts.map { it.field })
    }

    @Test fun `PK-02 never mixes nutrition from different bases`() {
        val result = full.merge(ProductCapture(basis = label(CaptureBasis.G), per100 = mapOf("kcal" to label(99.0))))
        assertEquals(full.basis, result.capture.basis)
        assertEquals(full.per100, result.capture.per100)
        assertEquals(listOf("basis"), result.conflicts.map { it.field })
    }

    @Test fun `PK-03 barcode is optional for save but required for share`() {
        assertTrue(full.completeToSave)
        assertTrue(full.completeToShare)
        assertTrue(full.copy(barcode = null).completeToSave)
        assertFalse(full.copy(barcode = null).completeToShare)
        assertFalse(full.copy(basis = null).completeToSave)
        assertFalse(full.copy(brand = null).completeToSave)
        assertFalse(full.copy(per100 = facts - "fat_g").completeToSave)
    }

    @Test fun `PK-03 required nutrients must all be label read to share`() {
        for (source in CaptureSource.entries) {
            val capture = full.copy(per100 = facts + ("protein_g" to Captured(10.0, source)))
            assertTrue(capture.completeToSave)
            assertEquals(source.label, capture.completeToShare)
        }
    }

    @Test fun `PK-03 accepts zero nutrients and rejects invalid numeric input`() {
        assertTrue(full.copy(per100 = facts.mapValues { label(0.0) }).completeToShare)
        for (amount in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertTrue(runCatching { full.copy(per100 = facts + ("kcal" to label(amount))) }.isFailure)
        }
        assertTrue(runCatching { full.copy(per100 = facts + ("unknown" to label(1.0))) }.isFailure)
        assertTrue(runCatching { full.copy(barcode = label("4006381333931")) }.isFailure)
    }

    @Test fun `PK-03 reference uses serving then pack then basis`() {
        val serving = CaptureMeasure(25.0, CaptureBasis.ML)
        assertEquals(CaptureReference(1.0, "serving", serving), full.copy(servingSize = label(serving)).reference())
        assertEquals(CaptureReference(1.0, "pack", CaptureMeasure(500.0, CaptureBasis.ML)), full.reference())
        assertEquals(CaptureReference(100.0, "ml"), full.copy(packSize = label("6 bottles")).reference())
        assertEquals(CaptureReference(100.0, "ml"), full.copy(packSize = label("50 g")).reference())
    }
}
