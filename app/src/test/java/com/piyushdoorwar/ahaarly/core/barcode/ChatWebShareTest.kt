package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.lookup.WebFood
import com.piyushdoorwar.ahaarly.core.lookup.WebSearch
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatWebShareTest {
    private val found = WebFood("Invented cookie", "Example", "150 g", "g",
        mapOf("kcal" to 450.0, "protein_g" to 6.0, "carbs_g" to 60.0, "fat_g" to 20.0),
        "8901234567890", "https://brand.test/cookie")

    private fun draft(save: PackagedSave) = CatalogDraftSubmission.fromChatWeb(save.food, save.pageBarcode, "1.0.0")

    @Test fun `LT-12a the draft carries the cited values and says the page showed the barcode`() {
        val save = requireNotNull(PackagedSave.fromWeb(found, null))
        assertTrue(save.complete)
        val draft = requireNotNull(draft(save))
        assertEquals("web_search", draft.source)
        assertEquals("chat", draft.capture)
        assertEquals("08901234567890", draft.barcode)
        assertEquals(true, draft.barcodeOnPage)
        assertEquals(450.0, draft.nutrients.getValue("kcal"), 0.0)
        assertTrue(draft.matchesSavedFood(save.food))
    }

    @Test fun `LT-12a the pack's own barcode wins and is marked as not on the page`() {
        val scanned = requireNotNull(canonicalBarcode("4006381333931"))
        assertEquals(false, draft(requireNotNull(PackagedSave.fromWeb(found, scanned)))?.barcodeOnPage)
        assertEquals(scanned, draft(requireNotNull(PackagedSave.fromWeb(found.copy(barcode = ""), scanned)))?.barcode)
    }

    @Test fun `LT-12a no valid barcode means no draft, and changed values are not web provenance`() {
        for (page in listOf("", "1234", "8901234567894")) {
            val save = requireNotNull(PackagedSave.fromWeb(found.copy(barcode = page), null))
            assertNull(save.food.barcode)
            assertNull(draft(save))
        }
        val save = requireNotNull(PackagedSave.fromWeb(found, null))
        val edited = save.afterReview(save.food.name, save.food.brand, save.food.size, emptySet(),
            100.0, "g", mapOf("kcal" to 450.0, "protein_g" to 10.0, "carbs_g" to 60.0, "fat_g" to 20.0), setOf("protein_g"))
        assertEquals(MyFoodSource.MANUAL, edited.food.source)
        assertEquals(WEB_READER, edited.labelReader)
        assertNull(draft(edited))
    }

    @Test fun `LT-12a the stored search result is read back, and other text is not`() {
        val text = WebSearch.result("end_turn", kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"type":"server_tool_use","id":"s1","name":"web_search"},
            {"type":"web_search_tool_result","tool_use_id":"s1","content":[{"type":"web_search_result","url":"https://brand.test/cookie"}]},
            {"type":"text","citations":[{"url":"https://brand.test/cookie","cited_text":"Energy 450 kcal"}],
             "text":"{\"name\":\"Invented cookie\",\"brand\":\"Example\",\"size\":\"150 g\",\"basis\":\"g\",\"barcode\":\"8901234567890\",\"sourceUrl\":\"https://brand.test/cookie\",\"nutrients\":{\"kcal\":450,\"protein_g\":6,\"carbs_g\":60,\"fat_g\":20}}"}]""")
            as kotlinx.serialization.json.JsonArray)
        assertEquals(found, WebSearch.found(text))
        assertNull(WebSearch.found(WebSearch.DECLINED))
        assertNull(WebSearch.found(WebSearch.NOTHING))
        assertNotNull(WebSearch.found(text))
    }
}
