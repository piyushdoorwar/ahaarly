package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.barcode.CaptureQuestions
import org.junit.Assert.*
import org.junit.Test

class PartialCaptureTest {
    private val partial = """{"name":"","brand":null,"size":null,"aliases":[],"portion":100,"unit":"ml",
        "equivalent_amount":null,"equivalent_unit":null,"values":[],"kcal":50,"protein_g":null,
        "carbs_g":5,"fat_g":2,"packaged":true,"capture_source":"label_photo"}"""

    @Test fun `PK-14 capture accepts partial evidence without making it saveable`() {
        val food = ChatPayload.editorDraft(partial, allowIncompleteCapture = true)
        assertNull(food.name)
        assertFalse(food.nutrients.containsKey("protein_g"))
        assertEquals("per_100.protein_g", CaptureQuestions.gaps(food).first().key)
        assertFalse(CaptureQuestions.complete(food))
        assertTrue(food.issues().isNotEmpty())
    }

    @Test fun `PK-14 ordinary drafts still reject missing essentials`() {
        assertThrows(IllegalArgumentException::class.java) { ChatPayload.editorDraft(partial) }
        assertThrows(IllegalArgumentException::class.java) {
            ChatPayload.editorDraft(partial.replace("\"packaged\":true", "\"packaged\":false"), allowIncompleteCapture = true)
        }
    }

    @Test fun `PK-14 incomplete capture still rejects invalid values and references`() {
        assertThrows(IllegalArgumentException::class.java) {
            ChatPayload.editorDraft(partial.replace("\"kcal\":50", "\"kcal\":-1"), allowIncompleteCapture = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ChatPayload.editorDraft(partial.replace("\"portion\":100", "\"portion\":0"), allowIncompleteCapture = true)
        }
    }
}
