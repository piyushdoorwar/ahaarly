package com.piyushdoorwar.ahaarly.core.insight

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LabelInsightsV2Test {
    @Serializable private data class Vector(
        val name: String, val basis: String, val classification: String, val verified: Boolean,
        val nutrients: Map<String, Double>, val labels: List<String>,
        val printedServing: Double? = null, val storedServing: Double? = null, val ineligible: Boolean = false,
        val check: Map<String, String> = emptyMap(),
    )
    @Test fun LI_24_25_shared_v2_vectors() {
        val vectors = checkNotNull(javaClass.getResourceAsStream("/golden-vectors-v2.json"))
            .bufferedReader().use { Json.decodeFromString<List<Vector>>(it.readText()) }
        assertTrue(vectors.size >= 130)
        for (v in vectors) {
            assertTrue(v.name, v.nutrients.keys.all { NutrientCatalog[it] != null })
            val result = LabelInsightsV2.evaluate(
                InsightInput(InsightOrigin.CATALOG, v.basis, v.nutrients, storedServing = v.storedServing, printedServing = v.printedServing),
                InsightClassification.valueOf(v.classification.uppercase(java.util.Locale.ROOT)), v.verified)
            if (v.ineligible) { assertNull(v.name, result); continue }
            assertNotNull(v.name, result)
            val r = checkNotNull(result)
            assertEquals(v.name, "LI-2026-2", r.ruleset)
            assertEquals(v.name, v.labels, r.labels.map { it.id })
            for ((id, outcome) in v.check) assertEquals(v.name, outcome, r.checks.single { it.id == id }.outcome)
        }
    }

    @Test fun LI_25_provenance_and_legacy_version_are_distinct() {
        val input = InsightInput(InsightOrigin.CATALOG, "g", mapOf("protein_g" to 10.2))
        assertEquals("high_protein", LabelInsights.evaluate(input)!!.labels.single().id)
        assertEquals("source_protein", LabelInsightsV2.evaluate(input, InsightClassification.FOOD, true)!!.labels.single().id)
        assertNull(LabelInsightsV2.evaluate(input.copy(origin = InsightOrigin.AI_ESTIMATE), InsightClassification.FOOD, true))
        assertNull(LabelInsightsV2.evaluate(input, InsightClassification.FOOD, false))
        val invalid = input.copy(nutrients = mapOf("sugar" to Double.NaN, "sodium" to Double.POSITIVE_INFINITY))
        val result = LabelInsightsV2.evaluate(invalid, InsightClassification.FOOD, true)!!
        assertTrue(result.labels.isEmpty())
        assertEquals("not_checked", result.checks.single { it.id == "low_sodium" }.outcome)
    }

    @Test fun LI_24_explanation_preserves_suppressed_low_and_portion_values() {
        val input = InsightInput(InsightOrigin.CATALOG, "ml", mapOf("sugar" to 2.5), printedServing = 600.0)
        val result = LabelInsightsV2.evaluate(input, InsightClassification.DRINK, true)!!
        val high = result.labels.single()
        assertEquals("portion", high.rule)
        assertEquals(15.0, high.value, 0.0)
        assertEquals(13.5, high.limit, 0.0)
        assertEquals("low_sugar", result.suppressed.single().id)
        val salt = LabelInsightsV2.evaluate(InsightInput(InsightOrigin.CATALOG, "g", mapOf("sodium" to 800.0)),
            InsightClassification.FOOD, true)!!.labels.single()
        assertEquals(2.0, salt.value, 0.000001)
        assertEquals("g", salt.unit)
    }
}
