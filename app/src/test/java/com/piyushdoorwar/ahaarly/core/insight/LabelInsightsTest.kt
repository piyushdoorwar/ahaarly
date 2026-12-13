package com.piyushdoorwar.ahaarly.core.insight

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LabelInsightsTest {
    @Serializable
    private data class Expected(val id: String, val rule: String, val energyPercent: Int? = null)

    @Serializable
    private data class Vector(
        val name: String, val basis: String, val nutrients: Map<String, Double>,
        val labels: List<Expected>, val printedServing: Double? = null,
        val storedServing: Double? = null, val missingIncludes: List<String> = emptyList(),
        val inconsistent: List<String> = emptyList(),
    )

    @Test fun LI_05_06_07_08_09_15_shared_golden_vectors() {
        val vectors = checkNotNull(javaClass.getResourceAsStream("/golden-vectors.json"))
            .bufferedReader().use { Json.decodeFromString<List<Vector>>(it.readText()) }
        assertTrue(vectors.isNotEmpty())
        for (v in vectors) {
            assertTrue(v.name, v.nutrients.keys.all { NutrientCatalog[it] != null })
            val result = checkNotNull(LabelInsights.evaluate(InsightInput(
                InsightOrigin.CATALOG, v.basis, v.nutrients, v.storedServing, v.printedServing)))
            assertEquals(v.name, "LI-2026-1", result.ruleset)
            assertEquals(v.name, v.labels, result.labels.map { Expected(it.id, it.rule, it.energyPercent) })
            assertTrue(v.name, result.notChecked.containsAll(v.missingIncludes))
            assertEquals(v.name, v.inconsistent, result.inconsistent)
        }
    }

    @Test fun LI_01_02_16_only_pack_data_and_mass_or_volume() {
        val input = InsightInput(InsightOrigin.CATALOG, "g", mapOf("sugar" to 30.0))
        assertNull(LabelInsights.evaluate(input.copy(origin = InsightOrigin.AI_ESTIMATE)))
        assertNull(LabelInsights.evaluate(input.copy(origin = InsightOrigin.UNKNOWN)))
        assertNull(LabelInsights.evaluate(input.copy(basis = "piece")))
        assertNull(LabelInsights.evaluate(input.copy(storedServing = 0.0)))
        assertNull(LabelInsights.evaluate(input.copy(storedServing = Double.NaN)))
        for (origin in listOf(InsightOrigin.CATALOG, InsightOrigin.PACK_LABEL, InsightOrigin.BARCODE_LINKED_SAVED)) {
            assertEquals("high_sugar", LabelInsights.evaluate(input.copy(origin = origin))!!.labels.single().id)
        }
        val scaled = LabelInsights.evaluate(input.copy(origin = InsightOrigin.BARCODE_LINKED_SAVED,
            nutrients = mapOf("protein_g" to 5.0), storedServing = 50.0))!!
        assertEquals(10.0, scaled.labels.single().per100, 0.0)
    }

    @Test fun LI_03_04_unknown_zero_and_inconsistent_are_distinct() {
        val result = LabelInsights.evaluate(InsightInput(InsightOrigin.PACK_LABEL, "g",
            mapOf("sugar" to 0.0, "fat_g" to 10.0, "saturated_fat" to 12.0, "protein_g" to 11.0)))!!
        assertFalse(result.notChecked.contains("sugar"))
        assertTrue(result.notChecked.contains("sodium"))
        assertEquals(listOf("fat_g", "saturated_fat"), result.inconsistent)
        assertEquals(listOf("high_protein"), result.labels.map { it.id })
        val salt = LabelInsights.evaluate(InsightInput(InsightOrigin.CATALOG, "g", mapOf("sodium" to 800.0)))!!
        assertEquals(2.0, salt.labels.single().value, 0.000001)
        assertEquals("g", salt.labels.single().unit)
    }

    @Test fun LI_06_portion_explanation_and_no_inferred_serving() {
        val input = InsightInput(InsightOrigin.PACK_LABEL, "ml", mapOf("kcal" to 44.0, "sugar" to 11.0))
        assertTrue(LabelInsights.evaluate(input)!!.labels.isEmpty())
        val label = LabelInsights.evaluate(input.copy(printedServing = 300.0))!!.labels.single()
        assertEquals("portion", label.rule)
        assertEquals(33.0, label.value, 0.0)
        assertEquals(13.5, label.limit, 0.0)
        assertEquals(11.0, label.per100, 0.0)
        assertEquals(300.0, label.serving!!, 0.0)
    }
}
