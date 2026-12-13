package com.piyushdoorwar.ahaarly.core.barcode

import org.junit.Assert.*
import org.junit.Test

class LabelCalibrationTest {
    private val printed = mapOf("kcal" to 60.0, "protein_g" to 3.0, "carbs_g" to 8.0,
        "fat_g" to 2.0, "sodium" to 50.0, "sugar" to 0.0)
    private val fixture = CalibrationFixture("fixture-1", "04006381333931", "fixture.jpg",
        "ml", printed, true)

    @Test fun LR_10_real_rules_compared_with_independent_printed_values() {
        val text = "Nutrition per 100 ml\nEnergy 60 kcal\nProtein 3 g\nTotal carbohydrate 8 g\nTotal fat 2 g\nSodium 0.05 g\nTotal sugar 0 g"
        val result = LabelCalibration.compare(fixture, CalibrationPath.RULES,
            LabelCalibration.rules(LabelRules.read(text)), 0)
        assertTrue(result.basisMatches)
        assertEquals(printed.keys, result.matched.toSet())
        assertTrue(result.missing.isEmpty())
        assertTrue(result.wrong.isEmpty())
        assertNull(result.usage)
        val refused = LabelCalibration.compare(fixture, CalibrationPath.RULES,
            LabelCalibration.rules(LabelRules.read(text.replace("per 100 ml", "per 100 ml per serving"))), 0)
        assertEquals("rules_rejected", refused.outcome)
        assertEquals(printed.keys, refused.missing.toSet())
    }

    @Test fun LR_10_scores_missing_zero_wrong_units_and_unverified_fields_separately() {
        val usage = CalibrationUsage("invented-model", 100, 20, 0, 0, "fixture")
        val result = LabelCalibration.compare(fixture, CalibrationPath.TEXT,
            CalibrationRead("ml", printed - "sugar" + mapOf("sodium" to 0.05, "fiber_g" to 1.0), "read", usage), 10)
        assertEquals(listOf("sugar"), result.missing)
        assertEquals(listOf("sodium"), result.wrong)
        assertEquals(listOf("fiber_g"), result.unverified)
        assertEquals(49.95, result.absoluteErrors.getValue("sodium"), 1e-6)
        assertEquals(usage, result.usage)
        val wrongBasis = LabelCalibration.compare(fixture, CalibrationPath.IMAGE,
            CalibrationRead("g", printed, "read", usage), 10)
        assertFalse(wrongBasis.basisMatches)
        assertEquals(printed.keys, wrongBasis.missing.toSet())
        assertTrue(wrongBasis.matched.isEmpty())
        assertTrue(wrongBasis.absoluteErrors.isEmpty())
    }

    @Test fun LR_10_requires_verified_unique_full_batch_and_keeps_seeding_gate() {
        assertThrows(IllegalArgumentException::class.java) { LabelCalibration.validateBatch(listOf(fixture)) }
        assertThrows(IllegalArgumentException::class.java) { LabelCalibration.validateBatch(List(50) { fixture }) }
        assertThrows(IllegalArgumentException::class.java) { fixture.copy(verified = false).validate() }
        assertFalse(CatalogCapturePolicy.localRulesOnlyAllowed(seeding = true))
    }
}
