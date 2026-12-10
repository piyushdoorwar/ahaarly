package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class ReplyReportTest {
    private val payload = ReplyReportPayload("a-random-reference", "Invented reply", "other", null, null, null, "0.0.0-dev")

    @Test fun `RP-02 exactly one reason and at most 500 comment characters`() {
        assertTrue(payload.valid())
        assertFalse(payload.copy(reason = "").valid())
        assertTrue(payload.copy(comment = "a".repeat(500)).valid())
        assertFalse(payload.copy(comment = "a".repeat(501)).valid())
    }
    @Test fun `RP-03 payload has only selected reply and permitted metadata`() {
        val fields = Json.parseToJsonElement(Json.encodeToString(payload)).jsonObject.keys
        assertEquals(setOf("id", "reply", "reason", "comment", "model", "promptVersion", "appVersion"), fields)
        assertFalse(payload.copy(comment = "sk-" + "ant-example").valid())
        assertEquals("Reply\nChoice\nInvented bowl\nWater 250 mL",
            reportText("Reply", "Choice", listOf("Invented bowl"), listOf("Water 250 mL")))
    }
}
