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
}
