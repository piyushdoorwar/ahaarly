package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import org.junit.Assert.*
import org.junit.Test

class CatalogCapturePolicyTest {
    private val code = "04006381333931"
    private val food = MyFood(name = "Invented milk", brand = "Example", size = "500 ml",
        barcode = code, portion = 100.0, unit = "ml", nutrients = mapOf(
            "kcal" to 50.0, "protein_g" to 3.0, "carbs_g" to 5.0, "fat_g" to 2.0),
        source = MyFoodSource.LABEL_PHOTO)

    @Test fun `PK-16 recheck retains saved facts instead of starting with only a barcode`() {
        assertEquals(food, CatalogCapturePolicy.initialFood(FoodReference("saved", food), MyFood(barcode = code), true, false))
        val other = food.copy(barcode = "00000096385074")
        assertEquals(other, CatalogCapturePolicy.initialFood(FoodReference("saved", food), other, true, false))
    }

    @Test fun `PK-16 seeding requires a barcode and has no saved food target`() {
        assertEquals(MyFood(barcode = code), CatalogCapturePolicy.initialFood(null, MyFood(barcode = code), true, true))
        assertThrows(IllegalArgumentException::class.java) {
            CatalogCapturePolicy.initialFood(FoodReference("saved", food), MyFood(barcode = code), true, true)
        }
        assertThrows(IllegalArgumentException::class.java) { CatalogCapturePolicy.initialFood(null, MyFood(), true, true) }
    }

    @Test fun `PK-16 fill missing facts while retaining scaled saved nutrition and provenance`() {
        val old = food.copy(brand = null, source = MyFoodSource.MANUAL, aliases = listOf("example"))
        val candidate = food.copy(portion = 200.0, nutrients = mapOf("protein_g" to 6.0, "fiber_g" to 1.0), barcode = null)
        val merged = CatalogCapturePolicy.preserveSaved(old, candidate)
        assertEquals("Example", merged.brand)
        assertEquals(code, merged.barcode)
        assertEquals(100.0, merged.nutrients.getValue("kcal"), 1e-9)
        assertEquals(1.0, merged.nutrients.getValue("fiber_g"), 1e-9)
        assertEquals(MyFoodSource.MANUAL, merged.source)
        assertEquals(old.aliases, merged.aliases)
    }

    @Test fun `PK-16 conflicting saved facts require review rather than silent replacement`() {
        assertThrows(IllegalArgumentException::class.java) {
            CatalogCapturePolicy.preserveSaved(food, food.copy(size = "250 ml"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogCapturePolicy.preserveSaved(food, food.copy(nutrients = food.nutrients + ("kcal" to 80.0)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogCapturePolicy.preserveSaved(food, food.copy(unit = "g"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CatalogCapturePolicy.preserveSaved(food, food.copy(barcode = "00000096385074"))
        }
        val serving = food.copy(portion = 1.0, unit = "serving", equivalent_amount = 100.0, equivalent_unit = "ml")
        assertThrows(IllegalArgumentException::class.java) {
            CatalogCapturePolicy.preserveSaved(serving, serving.copy(equivalent_amount = 200.0))
        }
    }

    @Test fun `PK-16 seeding must have complete verified label nutrition and no typed nutrient overrides`() {
        assertTrue(CatalogCapturePolicy.seedReady(food, code, "claude_text", emptySet()))
        assertTrue(CatalogCapturePolicy.seedReady(food, code, "claude_image", setOf("name")))
        assertFalse(CatalogCapturePolicy.seedReady(food, code, "ocr_rules", emptySet()))
        assertFalse(CatalogCapturePolicy.seedReady(food, code, "claude_text", setOf("per_100.kcal")))
        assertFalse(CatalogCapturePolicy.seedReady(food.copy(brand = null), code, "claude_text", emptySet()))
        assertFalse(CatalogCapturePolicy.seedReady(food.copy(source = MyFoodSource.MANUAL), code, "claude_image", emptySet()))
        assertFalse(CatalogCapturePolicy.seedReady(food, null, "claude_text", emptySet()))
        assertFalse(CatalogCapturePolicy.localRulesOnlyAllowed(true))
        assertTrue(CatalogCapturePolicy.localRulesOnlyAllowed(false))
    }

    @Test fun RSI_06_photo_identity_rejects_multiple_distinct_codes_before_capture() {
        val other = "00000096385074"
        assertNull(CatalogCapturePolicy.photoIdentityIssue(null, listOf(code, "4006381333931")))
        assertNull(CatalogCapturePolicy.photoIdentityIssue(code, emptyList()))
        assertEquals("ambiguous_target", CatalogCapturePolicy.photoIdentityIssue(null, listOf(code, other))?.code)
        assertEquals("ambiguous_target", CatalogCapturePolicy.photoIdentityIssue(code, listOf(other))?.code)
        assertEquals("ambiguous_target", CatalogCapturePolicy.photoIdentityIssue(code, listOf(code, other))?.code)
    }

    @Test fun RSI_06_missing_identity_follow_up_retains_label_values_and_asks_only_remaining_gap() {
        val partial = food.copy(name = null, brand = null)
        val candidate = food.copy(brand = null, portion = 200.0, nutrients = emptyMap(), barcode = null)
        val kept = CatalogCapturePolicy.preserveCaptureFollowUp(partial, candidate)
        assertEquals(food.name, kept.name)
        assertEquals(food.nutrients, kept.scale(100.0, "ml"))
        assertEquals(code, kept.barcode)
        assertEquals(MyFoodSource.LABEL_PHOTO, kept.source)
        assertEquals(listOf("brand"), CaptureQuestions.gaps(kept, includeBarcode = false).map { it.key })
        val complete = requireNotNull(CaptureQuestions.apply(kept, "brand", "Example"))
        assertTrue(CaptureQuestions.complete(complete))
        assertEquals(food.nutrients, complete.scale(100.0, "ml"))
    }

    @Test fun RSI_06_new_nutrients_require_label_evidence_and_keep_original_reference() {
        val partial = food.copy(portion = 1.0, unit = "serving", equivalent_amount = 200.0,
            equivalent_unit = "ml", nutrients = food.nutrients.mapValues { it.value * 2 })
        val incoming = food.copy(nutrients = food.nutrients + ("fiber_g" to 1.0))
        for ((candidate, evidence) in listOf(incoming to false,
            incoming.copy(source = MyFoodSource.AI_ESTIMATE) to true,
            incoming.copy(source = MyFoodSource.MANUAL) to true)) {
            assertThrows(com.piyushdoorwar.ahaarly.core.chat.SkillRejected::class.java) {
                CatalogCapturePolicy.preserveCaptureFollowUp(partial, candidate, evidence)
            }
        }
        val merged = CatalogCapturePolicy.preserveCaptureFollowUp(partial, incoming, true)
        assertEquals(partial.portion, merged.portion)
        assertEquals(partial.unit, merged.unit)
        assertEquals(partial.equivalent_amount, merged.equivalent_amount)
        assertEquals(partial.nutrients, merged.nutrients.filterKeys { it in partial.nutrients })
        assertEquals(2.0, merged.nutrients.getValue("fiber_g"), 1e-9)
    }

    @Test fun RSI_04_conflicting_follow_up_is_typed_and_never_replaces_existing_label() {
        for (candidate in listOf(food.copy(size = "250 ml"), food.copy(unit = "g"),
            food.copy(nutrients = food.nutrients + ("kcal" to 80.0)),
            food.copy(barcode = "00000096385074"))) {
            val error = assertThrows(com.piyushdoorwar.ahaarly.core.chat.SkillRejected::class.java) {
                CatalogCapturePolicy.preserveCaptureFollowUp(food, candidate)
            }
            assertEquals("invalid_label", error.issues.single().code)
        }
        assertFalse(CatalogCapturePolicy.seedReady(food, code, "ocr_rules", emptySet()))
    }

    @Test fun `PK-16 only an authoritative catalog miss permits a seed submission`() {
        assertTrue(CatalogCapturePolicy.confirmedMiss(404, "product_not_found"))
        assertFalse(CatalogCapturePolicy.confirmedMiss(404, "other"))
        assertFalse(CatalogCapturePolicy.confirmedMiss(429, "product_not_found"))
        assertFalse(CatalogCapturePolicy.confirmedMiss(503, null))
    }
}
