package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DraftValidationTest {
    private fun draft(protein: String = "12", packaged: Boolean = false, brand: String = "null", size: String = "null") = """
        {"name":"Invented granola","brand":$brand,"size":$size,"aliases":[],"portion":40,"unit":"g","equivalent_amount":null,
        "equivalent_unit":null,"values":[{"nutrient":"sugar","amount":0}],"kcal":180,"protein_g":$protein,"carbs_g":24,
        "fat_g":0,"packaged":$packaged}
    """.trimIndent()

    private fun rejected(input: String): String = try {
        ChatPayload.editorDraft(input)
        fail("expected a rejection")
        ""
    } catch (e: IllegalArgumentException) {
        e.message.orEmpty()
    }

    @Test
    fun `SK-16 a complete draft keeps zero values and the four macros`() {
        val food = ChatPayload.editorDraft(draft())
        assertEquals(0.0, food.nutrients["fat_g"])
        assertEquals(12.0, food.nutrients["protein_g"])
        assertEquals(0.0, food.nutrients["sugar"])
    }

    @Test
    fun `SK-16 a missing macro is rejected with a reason for Claude`() {
        assertTrue(rejected(draft(protein = "null")).startsWith("draft_my_food.protein_g: missing"))
    }

    @Test
    fun `SK-16 a packaged product needs brand and size`() {
        val message = rejected(draft(packaged = true))
        assertTrue(message.contains("draft_my_food.brand"))
        assertTrue(message.contains("draft_my_food.size"))
        ChatPayload.editorDraft(draft(packaged = true, brand = "\"Example Mills\"", size = "\"500 g\""))
    }
}
