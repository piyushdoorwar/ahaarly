package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import org.junit.Assert.*
import org.junit.Test

class CaptureQuestionsTest {
    private val label = MyFood(portion = 100.0, unit = "ml",
        nutrients = mapOf("kcal" to 50.0, "protein_g" to 3.0, "carbs_g" to 5.0, "fat_g" to 2.0),
        barcode = "04006381333931", source = MyFoodSource.LABEL_PHOTO)

    @Test fun `PK-14 nutrition gaps precede identity and optional barcode`() {
        val gaps = CaptureQuestions.gaps(MyFood()).map { it.key }
        assertEquals(listOf("basis") + NutrientCatalog.required.map { "per_100." + it.key } +
            listOf("name", "brand", "pack_size", "barcode"), gaps)
        assertEquals(listOf("name", "brand", "pack_size"), CaptureQuestions.gaps(label).map { it.key })
    }

    @Test fun `PK-14 answering one gap advances to the next and never asks again`() {
        val named = requireNotNull(CaptureQuestions.apply(label, "name", "Invented drink"))
        assertEquals("brand", CaptureQuestions.gaps(named).first().key)
        assertNull(CaptureQuestions.apply(named, "name", "Other"))
        val branded = requireNotNull(CaptureQuestions.apply(named, "brand", "Example"))
        val packed = requireNotNull(CaptureQuestions.apply(branded, "pack_size", "500 ml"))
        assertTrue(CaptureQuestions.complete(packed))
        assertTrue(CaptureQuestions.complete(packed.copy(barcode = null)))
        assertEquals("barcode", CaptureQuestions.gaps(packed.copy(barcode = null)).single().key)
    }

    @Test fun `PK-15 explicit pack size text is recognized without guessing unrelated requests`() {
        assertEquals("500 ml", CaptureQuestions.typedPackSize("it's the 500 ml pack"))
        assertEquals("1 L", CaptureQuestions.typedPackSize("1 L"))
        assertNull(CaptureQuestions.typedPackSize("I drank 500 ml"))
        assertNull(CaptureQuestions.typedPackSize("Is this a 500 ml pack?"))
        assertNull(CaptureQuestions.typedPackSize("0 ml"))
    }

    @Test fun `PK-15 a later AI draft cannot replace typed identity`() {
        val old = label.copy(name = "Invented drink", size = "500 ml")
        assertEquals(old.size, CaptureQuestions.protect(old, old.copy(size = null), setOf("pack_size")).size)
        assertThrows(IllegalArgumentException::class.java) {
            CaptureQuestions.protect(old, old.copy(size = "250 ml"), setOf("pack_size"))
        }
    }

    @Test fun `PK-15 typed nutrient is scaled and cannot acquire label provenance`() {
        val partial = label.copy(portion = 1.0, unit = "serving", equivalent_amount = 200.0,
            equivalent_unit = "ml", nutrients = label.nutrients.filterKeys { it != "protein_g" }.mapValues { it.value * 2 })
        val filled = requireNotNull(CaptureQuestions.apply(partial, "per_100.protein_g", "3"))
        assertEquals(6.0, filled.nutrients.getValue("protein_g"), 1e-9)
        assertEquals(MyFoodSource.MANUAL, filled.source)
        val candidate = label.copy(source = MyFoodSource.LABEL_PHOTO)
        val protected = CaptureQuestions.protect(filled, candidate, setOf("per_100.protein_g"))
        assertEquals(3.0, protected.nutrients.getValue("protein_g"), 1e-9)
        assertEquals(MyFoodSource.MANUAL, protected.source)
        assertThrows(IllegalArgumentException::class.java) {
            CaptureQuestions.protect(filled, candidate.copy(nutrients = candidate.nutrients + ("protein_g" to 4.0)), setOf("per_100.protein_g"))
        }
    }

    @Test fun `PK-14 a basis selection never reinterprets unknown existing amounts`() {
        assertNull(CaptureQuestions.apply(MyFood(nutrients = mapOf("kcal" to 80.0)), "basis", "ml"))
        val basis = requireNotNull(CaptureQuestions.apply(MyFood(), "basis", "ml"))
        assertEquals("ml", basis.unit)
        assertEquals("per_100." + NutrientCatalog.required.first().key, CaptureQuestions.gaps(basis).first().key)
        assertNull(CaptureQuestions.apply(basis, "per_100.kcal", "-1"))
        assertNull(CaptureQuestions.apply(basis, "per_100.kcal", "NaN"))
    }
}
