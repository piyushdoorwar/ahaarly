package com.piyushdoorwar.ahaarly.core.lookup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchTest {
    @Test fun `LT-14 a query with personal details, a link or two lines is refused`() {
        assertNull(WebSearch.problem("Example oat cookies 150 g"))
        for (bad in listOf("", "a".repeat(101), "oats\nbar", "mail me a@b.com", "https://x.test", "shop.example.com oats",
            "call +91 98765 43210")) assertNotNull(bad, WebSearch.problem(bad))
    }

    private fun blocks(url: String, cited: String = url) = Json.parseToJsonElement(
        """[{"type":"server_tool_use","id":"s1","name":"web_search"},
        {"type":"web_search_tool_result","tool_use_id":"s1","content":[{"type":"web_search_result","url":"$url"}]},
        {"type":"text","citations":[{"url":"$cited","cited_text":"Energy 450 kcal per 100 g"}],
         "text":"{\"name\":\"Test cookie\",\"basis\":\"g\",\"sourceUrl\":\"$url\",\"nutrients\":{\"kcal\":450,\"protein_g\":6,\"carbs_g\":60,\"fat_g\":20}}"}]""").jsonArray

    @Test fun `LT-12 LT-18 only a cited HTTPS page is returned`() {
        val result = WebSearch.result("end_turn", blocks("https://brand.test/cookie"))
        assertEquals(setOf("https://brand.test/cookie"), WebSearch.returnedUrls(result))
        assertTrue("kcal=450" in result)
        assertEquals(WebSearch.NOTHING, WebSearch.result("end_turn", blocks("http://brand.test/cookie")))
        assertEquals(WebSearch.NOTHING, WebSearch.result("end_turn", blocks("https://brand.test/a", "https://other.test/")))
        assertTrue(WebSearch.returnedUrls("source_url: https://typed.test/").isEmpty())
    }
}
