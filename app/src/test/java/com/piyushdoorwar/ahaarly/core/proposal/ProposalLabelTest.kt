package com.piyushdoorwar.ahaarly.core.proposal

import com.piyushdoorwar.ahaarly.core.barcode.Captured
import com.piyushdoorwar.ahaarly.core.barcode.CaptureBasis
import com.piyushdoorwar.ahaarly.core.barcode.CaptureSource
import com.piyushdoorwar.ahaarly.core.barcode.ProductCapture
import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.*
import org.junit.Test

class ProposalLabelTest {
    private val label = ProposalLabel(name = "Example drink", brand = "Example", pack_size = "500 ml",
        serving_size = "125 ml", basis = "ml", per_100 = listOf(LabelNutrient("kcal", 40.0),
            LabelNutrient("protein_g", 2.0), LabelNutrient("carbs_g", 5.0), LabelNutrient("fat_g", 1.0)))
    private val fixed = MyFood(name = "Example drink", brand = "Example", size = "0.5 L", portion = 100.0,
        unit = "ml", nutrients = label.values())
    private val eaten = label.values().mapValues { it.value * 2.5 }

    @Test fun `RSI-06 reject a different saved product and another label's scaled nutrients`() {
        val active = ProductCapture(basis = Captured(CaptureBasis.ML, CaptureSource.OCR_RULES),
            per100 = mapOf("kcal" to Captured(40.0, CaptureSource.OCR_RULES)))
        val selected = fixed.copy(barcode = "04006381333931")
        assertTrue(activeLabelProblems(label, "4006381333931", selected, listOf(active)).isEmpty())
        assertTrue(activeLabelProblems(label, "96385074", selected, listOf(active)).any { it.first == "my_food_id" })
        val different = label.copy(per_100 = listOf(LabelNutrient("kcal", 80.0)))
        assertTrue(activeLabelProblems(different, "4006381333931", selected, listOf(active)).any { it.first == "label.per_100.kcal" })
        assertTrue(activeLabelProblems(label.copy(basis = "g"), null, null, listOf(active)).any { it.first == "label.basis" })
        assertTrue(activeLabelProblems(label, null, null, emptyList()).isEmpty())
    }

    @Test fun `RSI-06 permits ordinary meals and one isolated label row`() {
        assertNull(labelAssociationIssue(emptyList()))
        assertNull(labelAssociationIssue(listOf(null, null)))
        assertNull(labelAssociationIssue(listOf(label)))
        assertNull(labelAssociationIssue(listOf(null, label, null)))
    }

    @Test fun `RSI-06 rejects multiple label claims even if identical or separated by ordinary rows`() {
        for (labels in listOf(listOf(label, label), listOf(label, null, label.copy(name = "Other pack")))) {
            val issue = requireNotNull(labelAssociationIssue(labels))
            assertEquals("ambiguous_product", issue.code)
            assertTrue(issue.reason.contains("review other packs separately", ignoreCase = true))
        }
    }

    @Test fun `PK-06 accepts valid scaled label values`() {
        assertTrue(labelProblems(label, 250.0, "ml", eaten, fixed, true).isEmpty())
        assertTrue(labelProblems(label, 0.25, "l", eaten, fixed, true).isEmpty())
    }

    @Test fun `PK-06 accepts measured serving and pack amounts`() {
        assertTrue(labelProblems(label, 2.0, "servings", eaten, null, true).isEmpty())
        assertTrue(labelProblems(label, 0.5, "pack", eaten, null, true).isEmpty())
    }

    @Test fun `PK-06 rejects incorrect scale and unknown conversions`() {
        assertTrue(labelProblems(label, 100.0, "ml", eaten, null, true).any { it.first == "label.per_100.kcal" })
        assertTrue(labelProblems(label, 250.0, "g", eaten, null, true).any { it.first == "label.per_100" })
        assertTrue(labelProblems(label.copy(serving_size = null), 2.0, "servings", eaten, null, true).any { it.first == "label.per_100" })
    }

    @Test fun `PK-06 rejects conflicting fixed identity and nutrition`() {
        val changed = label.copy(brand = "Other", per_100 = listOf(LabelNutrient("kcal", 41.0)))
        val errors = labelProblems(changed, 100.0, "ml", mapOf("kcal" to 41.0), fixed, true)
        assertEquals(setOf("label.brand", "label.per_100.kcal"), errors.map { it.first }.toSet())
    }

    @Test fun `PK-06a accepts a slip and rejects a wrong amount`() {
        val partial = label.copy(per_100 = listOf(LabelNutrient("protein_g", 2.34)))
        assertTrue(labelProblems(partial, 100.0, "ml", mapOf("protein_g" to 2.3), null, true).isEmpty())
        assertFalse(labelProblems(partial, 100.0, "ml", mapOf("protein_g" to 2.9), null, true).isEmpty())
        // A nutrient left out of the item is filled, not refused.
        assertTrue(labelProblems(partial, 100.0, "ml", emptyMap(), null, true).isEmpty())
        // Stored values are not Claude's arithmetic, so they still match within rounding.
        assertFalse(labelProblems(partial, 100.0, "ml", mapOf("protein_g" to 2.5), null, true, estimated = false).isEmpty())
    }

    @Test fun `PK-06a each limit is the larger of 10 percent and 1 kcal or half a unit`() {
        fun accepted(key: String, per100: Double, eaten: Double) = labelProblems(
            label.copy(per_100 = listOf(LabelNutrient(key, per100))), 100.0, "ml", mapOf(key to eaten), null, true).isEmpty()
        for ((key, value, limit) in listOf(Triple("kcal", 400.0, 40.0), Triple("kcal", 5.0, 1.0), Triple("kcal", 0.0, 1.0),
            Triple("protein_g", 20.0, 2.0), Triple("protein_g", 2.0, 0.5), Triple("sodium", 300.0, 30.0), Triple("sodium", 0.0, 0.5))) {
            assertTrue("$key $value", accepted(key, value, value + limit))
            assertFalse("$key $value", accepted(key, value, value + limit + 0.01))
            if (value >= limit) {
                assertTrue("$key $value", accepted(key, value, value - limit))
                assertFalse("$key $value", accepted(key, value, value - limit - 0.01))
            }
        }
    }

    @Test fun `PK-06a the label's own scaled values replace a slip and fill what is missing`() {
        val printed = label.copy(per_100 = listOf(LabelNutrient("kcal", 402.0), LabelNutrient("protein_g", 7.3),
            LabelNutrient("fiber_g", 3.0), LabelNutrient("sodium", 310.0), LabelNutrient("sugar", 0.0)))
        val item = ProposalParser.parse("""{"items":[{"name":"Invented puffs","quantity":40,"unit":"ml","meal_type":"snack",
            "kcal":165,"protein_g":9,"carbs_g":22,"fat_g":6,"extra_nutrients":[{"nutrient":"sugar","amount":0.4},
            {"nutrient":"iron","amount":1.2}],"confidence":"high"}]}""").single()
        val eaten = requireNotNull(labelEaten(printed, item.quantity, item.unit))
        val used = item.withLabelValues(eaten)
        assertEquals(160.8, used.kcal!!, 1e-9)
        assertEquals(9.0, used.protein!!, 1e-9) // too far off: kept, so that the check refuses it
        assertEquals(22.0, used.carbs!!, 1e-9) // not on the label
        assertEquals(1.2, used.fibre!!, 1e-9)
        assertEquals(mapOf("sugar" to 0.0, "iron" to 1.2, "sodium" to 124.0), used.extras)
        assertNull(labelEaten(printed, 2.0, "bowl"))
    }

    @Test fun `PK-06 rejects duplicate unknown negative or nonfinite nutrients`() {
        for (values in listOf(listOf(LabelNutrient("kcal", 1.0), LabelNutrient("kcal", 1.0)),
            listOf(LabelNutrient("unknown", 1.0)), listOf(LabelNutrient("kcal", -1.0)),
            listOf(LabelNutrient("kcal", Double.NaN)))) {
            assertFalse(labelProblems(label.copy(per_100 = values), 100.0, "ml", mapOf("kcal" to 1.0), null, true).isEmpty())
        }
    }

    @Test fun `PK-06 permits partial label but rejects empty or photo-free label`() {
        assertTrue(labelProblems(ProposalLabel(brand = "Example"), 1.0, "pack", emptyMap(), null, true).isEmpty())
        assertFalse(labelProblems(ProposalLabel(), 1.0, "pack", emptyMap(), null, true).isEmpty())
        assertFalse(labelProblems(label, 250.0, "ml", eaten, null, false).isEmpty())
        assertFalse(labelProblems(label.copy(basis = null), 250.0, "ml", eaten, null, true).isEmpty())
    }
}
