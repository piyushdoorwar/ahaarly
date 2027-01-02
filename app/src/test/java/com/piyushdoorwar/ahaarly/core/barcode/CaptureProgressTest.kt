package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.barcode.CaptureRow.*
import com.piyushdoorwar.ahaarly.core.barcode.CaptureRowState.*
import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.*
import org.junit.Test

class CaptureProgressTest {
    private val empty = MyFood()
    private fun states(food: MyFood, work: CaptureWork?, failed: Set<CaptureRow> = emptySet()) =
        CaptureProgress.rows(food, work, failed).values.toList()
    private val capture = requireNotNull(LabelRules.read("Per 100 g\nEnergy 120 kcal\nProtein 10 g\nCarbohydrate 11 g\nFat 4 g").capture)

    @Test fun `LR-18 every missing row looks while working, and the barcode stops after the last photo`() {
        assertEquals(List(5) { LOOKING }, states(empty, CaptureWork()))
        assertEquals(listOf(LOOKING, LOOKING, LOOKING, LOOKING, MISSING), states(empty, CaptureWork(phoneDone = true)))
        assertEquals(List(5) { MISSING }, states(empty, null))
    }

    @Test fun `LR-18 the phone fills only a decoded barcode and an accepted table`() {
        assertEquals(setOf(BARCODE), CaptureProgress.phone(listOf("4006381333931"), emptyList()))
        assertEquals(emptySet<CaptureRow>(), CaptureProgress.phone(listOf("4006381333931", "96385074"), emptyList()))
        assertEquals(setOf(NUTRITION), CaptureProgress.phone(emptyList(), listOf(capture)))
    }

    @Test fun `LR-18 a second look keeps the first reply's rows and looks for the rest`() {
        assertEquals(listOf(LOOKING, LOOKING, FOUND, LOOKING, MISSING),
            states(MyFood(brand = "Invented"), CaptureWork(phoneDone = true)))
        assertFalse(CaptureProgress.asksQuestion(CaptureWork()))
        assertTrue(CaptureProgress.asksQuestion(null))
    }

    @Test fun `LR-18 a failed message keeps what the phone read and a retry looks again`() {
        assertEquals(listOf(MISSING, MISSING, MISSING, MISSING, FOUND), states(empty, null, setOf(BARCODE)))
        assertEquals(listOf(LOOKING, LOOKING, LOOKING, LOOKING, FOUND), states(empty, CaptureWork(setOf(BARCODE), true)))
    }

    @Test fun `LR-18 facts found together keep row order and are announced once`() {
        val rows = CaptureProgress.rows(empty, CaptureWork(setOf(BARCODE, PACK_SIZE, NUTRITION, BRAND, NAME), true))
        assertEquals(CaptureRow.entries, CaptureProgress.newlyFound(emptySet(), rows))
        assertEquals("Found: brand, barcode", CaptureProgress.announcement(CaptureProgress.newlyFound(setOf(NUTRITION, NAME, PACK_SIZE), rows)))
        assertNull(CaptureProgress.announcement(emptyList()))
    }
}
