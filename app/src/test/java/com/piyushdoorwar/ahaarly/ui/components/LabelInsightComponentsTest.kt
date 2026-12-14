package com.piyushdoorwar.ahaarly.ui.components

import com.piyushdoorwar.ahaarly.core.insight.*
import org.junit.Assert.*
import org.junit.Test

class LabelInsightComponentsTest {
    @Test fun LI_10_11_14_visibility_and_opt_out() {
        val empty = InsightResult("LI-2026-1", emptyList(), emptyList(), emptyList())
        val missing = empty.copy(notChecked = listOf("sugar"))
        val high = LabelInsights.evaluate(InsightInput(InsightOrigin.CATALOG, "g", mapOf("sugar" to 30.0)))!!
        assertFalse(showInsightRow(true, null, false))
        assertFalse(showInsightRow(true, empty, false))
        assertTrue(showInsightRow(true, missing, false))
        assertFalse(showInsightRow(true, missing, true))
        assertTrue(showInsightRow(true, high, true))
        assertFalse(showInsightRow(false, high, false))
        assertFalse(showInsightRow(false, high, true))
    }

    @Test fun LI_12_13_experimental_notice_and_versioned_methodology() {
        assertEquals(7, LabelInsights.thresholds().size)
        assertEquals("LI-2026-1", LabelInsights.rulesetId)
        assertEquals(22.5, LabelInsights.thresholds().first().food, 0.0)
        assertTrue(LABEL_INSIGHT_NOTE.contains("no label does not mean low"))
        assertTrue(LABEL_INSIGHT_NOTE.contains("Experimental"))
        assertTrue(LABEL_INSIGHT_TERMS_URL.endsWith("/terms/"))
        val banned = listOf("unhealthy", "bad", "avoid", "junk")
        assertTrue(LabelInsights.thresholds().none { rule -> banned.any { rule.label.lowercase().contains(it) } })
    }
    @Test fun LI_26_v2_visibility_and_versioned_evidence() {
        val input = InsightInput(InsightOrigin.CATALOG, "g", mapOf("sugar" to 30.0, "protein_g" to 12.0))
        val result = LabelInsightsV2.evaluate(input, InsightClassification.FOOD, true)!!
        assertTrue(showNutritionInsightRow(true, result, false))
        assertTrue(showNutritionInsightRow(true, result, true))
        assertFalse(showNutritionInsightRow(false, result, false))
        val unknown = LabelInsightsV2.evaluate(input, InsightClassification.UNKNOWN, true)!!
        assertTrue(showNutritionInsightRow(true, unknown, false))
        assertFalse(showNutritionInsightRow(true, unknown, true))
        val food = com.piyushdoorwar.ahaarly.core.model.MyFood(name = "Invented snack", barcode = "01234567890128",
            portion = 100.0, unit = "g", nutrients = input.nutrients)
        assertTrue(sameInsightValues(food, food.copy(aliases = listOf("Snack"))))
        assertFalse(sameInsightValues(food, food.copy(barcode = "00000096385074")))
        assertFalse(sameInsightValues(food, food.copy(nutrients = mapOf("sugar" to 0.0))))
        assertFalse(sameInsightValues(food, food.copy(sourceUrl = "https://example.com/other")))
        val trans = LabelInsightsV2.evaluate(input.copy(nutrients = mapOf("trans_fat" to 0.2)), InsightClassification.FOOD, true)!!.labels.single()
        assertEquals("Trans fat ≥0.2 g/100 g", nutritionInsightLabel(trans, "g"))
        assertEquals(12, LabelInsightsV2.thresholds().size)
    }
}
