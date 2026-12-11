package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.proposal.LabelNutrient
import com.piyushdoorwar.ahaarly.core.proposal.ProposalLabel
import org.junit.Assert.*
import org.junit.Test

class PackagedSaveTest {
    private val code = "04006381333931"
    private val label = ProposalLabel(name = "Example drink", brand = "Example", pack_size = "500 ml",
        serving_size = "125 ml", basis = "ml", per_100 = listOf(LabelNutrient("kcal", 40.0),
            LabelNutrient("protein_g", 2.0), LabelNutrient("carbs_g", 5.0), LabelNutrient("fat_g", 1.0)))
    private val draft = PackagedSave.fromLabel(label, code)

    @Test fun `PK-08 saves the printed reference serving not the eaten amount`() {
        assertTrue(draft.complete)
        assertEquals(1.0, draft.food.portion)
        assertEquals("serving", draft.food.unit)
        assertEquals(125.0, draft.food.equivalent_amount)
        assertEquals(50.0, draft.food.nutrients.getValue("kcal"), 1e-9)
        assertEquals(MyFoodSource.LABEL_PHOTO, draft.food.source)
        assertEquals(code, draft.food.barcode)
    }

    @Test fun `PK-08 uses pack or per-100 when serving is absent`() {
        val pack = PackagedSave.fromLabel(label.copy(serving_size = null), null)
        assertTrue(pack.complete)
        assertEquals("pack", pack.food.unit)
        assertEquals(200.0, pack.food.nutrients.getValue("kcal"), 1e-9)
        val hundred = PackagedSave.fromLabel(label.copy(serving_size = null, pack_size = "6 bottles"), null)
        assertEquals(100.0, hundred.food.portion)
        assertEquals("ml", hundred.food.unit)
    }

    @Test fun `PK-07 incomplete data cannot auto save`() {
        val incomplete = PackagedSave.fromLabel(label.copy(brand = null), code)
        assertFalse(incomplete.complete)
        assertEquals(listOf("brand"), incomplete.missing)
    }

    @Test fun `PK-09 matches barcode before identity`() {
        val local = FoodReference("barcode", draft.food)
        val other = FoodReference("identity", draft.food.copy(barcode = null))
        assertEquals(local, draft.match(listOf(other, local)).existing)
    }

    @Test fun `PK-09 matched identity can attach missing barcode`() {
        val existing = FoodReference("saved", draft.food.copy(barcode = null, portion = 100.0, unit = "ml",
            equivalent_amount = null, equivalent_unit = null, nutrients = label.values()))
        val match = draft.match(listOf(existing))
        assertEquals(PackagedMatchKind.MATCH, match.kind)
        assertTrue(match.attachBarcode)
    }

    @Test fun `PK-09 changed nutrition never silently replaces saved food`() {
        val existing = FoodReference("saved", draft.food.copy(nutrients = draft.food.nutrients + ("kcal" to 80.0)))
        val match = draft.match(listOf(existing))
        assertEquals(PackagedMatchKind.DIFFERENT, match.kind)
        assertFalse(match.attachBarcode)
        assertEquals(existing, match.existing)
    }

    @Test fun `PK-09 ambiguous identity does not create a duplicate`() {
        val existing = draft.food.copy(barcode = null)
        assertEquals(PackagedMatchKind.AMBIGUOUS, draft.match(listOf(FoodReference("a", existing), FoodReference("b", existing))).kind)
        assertEquals(PackagedMatchKind.NEW, draft.match(listOf(FoodReference("c", existing.copy(barcode = "05901234123457")))).kind)
    }
}
