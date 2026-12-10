package com.piyushdoorwar.ahaarly.core.barcode

import com.anthropic.core.jsonMapper
import com.anthropic.models.beta.messages.BetaToolUnion
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class CitedProductSearchTest {
    private val code = requireNotNull(canonicalBarcode("1234567890128"))
    private val url = "https://example.com/fixture-oats"
    private val nutrients = mapOf("kcal" to 380.0, "protein_g" to 12.0, "carbs_g" to 65.0, "fat_g" to 8.0)
    private fun response(source: String = url, cited: String = url, evidence: String = "GTIN 1234567890128; energy 380 kcal, protein 12 g, carbohydrates 65 g, fat 8 g per 100 g",
        barcode: String = code, values: Map<String, Double> = nutrients, search: Boolean = true): JsonArray {
        val result = buildJsonObject {
            put("barcode", barcode); put("name", "Invented oats"); put("brand", "Fixture")
            put("size", "500 g"); put("basis", "g"); put("sourceUrl", source)
            put("nutrients", buildJsonObject { values.forEach { (key, value) -> put(key, value) } })
        }
        return buildJsonArray {
            if (search) {
                add(buildJsonObject { put("type", "server_tool_use"); put("name", "web_search"); put("id", "srvtoolu_fixture") })
                add(buildJsonObject {
                    put("type", "web_search_tool_result"); put("tool_use_id", "srvtoolu_fixture")
                    put("content", buildJsonArray { add(buildJsonObject { put("type", "web_search_result"); put("url", url) }) })
                })
            }
            add(buildJsonObject {
                put("type", "text"); put("text", result.toString())
                put("citations", buildJsonArray { add(buildJsonObject {
                    put("type", "web_search_result_location"); put("url", cited); put("cited_text", evidence)
                }) })
            })
        }
    }

    @Test fun `SC-06 pinned SDK decodes bounded web search tool`() {
        val tool = jsonMapper().readValue(CitedProductSearch.tool, BetaToolUnion::class.java)
        assertTrue(tool.isWebSearchTool20250305())
        assertEquals(3L, tool.asWebSearchTool20250305().maxUses().get().toLong())
        assertTrue(CitedProductSearch.request(code).contains(code))
    }

    @Test fun `SC-06 requires matching provider result citation and exact barcode evidence`() {
        val food = requireNotNull(CitedProductSearch.parse(code, "end_turn", response()))
        assertEquals(MyFoodSource.WEB_SEARCH, food.source)
        assertEquals(url, food.sourceUrl)
        assertEquals(nutrients, food.nutrients)
        assertNull(CitedProductSearch.parse(code, "pause_turn", response()))
        assertNull(CitedProductSearch.parse(code, "end_turn", response(search = false)))
        assertNull(CitedProductSearch.parse(code, "end_turn", response(source = "https://example.com/guessed")))
        assertNull(CitedProductSearch.parse(code, "end_turn", response(cited = "https://example.com/other")))
        assertNull(CitedProductSearch.parse(code, "end_turn", response(evidence = "No code shown")))
        assertNull(CitedProductSearch.parse(code, "end_turn", response(evidence = "GTIN 1234567890128")))
        assertNull(CitedProductSearch.parse(code, "end_turn", response(barcode = "invalid")))
        assertNull(CitedProductSearch.parse(code, "end_turn", response(values = nutrients - "fat_g")))
    }

    @Test fun `SC-07 web contribution excludes label fields and rejects changed nutrition`() {
        val food = requireNotNull(CitedProductSearch.parse(code, "end_turn", response()))
        val draft = requireNotNull(CatalogDraftSubmission.fromWeb(food, "fixture"))
        assertEquals("web_search", draft.source)
        assertEquals(url, draft.sourceUrl)
        assertNull(draft.barcodeMatch)
        assertNull(draft.labelReader)
        assertEquals(nutrients, draft.nutrients)
        assertNull(CatalogDraftSubmission.fromWeb(food.copy(nutrients = nutrients + ("fat_g" to 9.0)).afterManualEdit(food), "fixture"))
        assertNull(CatalogDraftSubmission.fromWeb(food.copy(sourceUrl = null), "fixture"))
    }
}
