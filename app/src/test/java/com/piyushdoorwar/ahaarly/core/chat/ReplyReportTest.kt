package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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
    @Test fun `LK-27 Send report names why it is off`() {
        assertNull(payload.sendBlocker())
        assertEquals("Choose a reason to send this report.", payload.copy(reason = "").sendBlocker())
        assertEquals("This report is too long or contains credentials and cannot be sent.",
            payload.copy(comment = "a".repeat(501)).sendBlocker())
        assertNotNull(payload.copy(comment = "sk-" + "ant-example").sendBlocker())
    }
    @Test fun `RP-03 payload has only selected reply and permitted metadata`() {
        val fields = Json.parseToJsonElement(Json.encodeToString(payload)).jsonObject.keys
        assertEquals(setOf("id", "reply", "reason", "comment", "model", "promptVersion", "appVersion"), fields)
        assertFalse(payload.copy(comment = "sk-" + "ant-example").valid())
        assertEquals("Reply\nChoice\nInvented bowl\nWater 250 mL",
            reportText("Reply", "Choice", listOf("Invented bowl"), listOf("Water 250 mL")))
    }

    @Test fun `RP-03 a My Foods draft reports readable values without raw tool data`() {
        val blocks = Json.decodeFromString<JsonArray>(
            """[{"type":"tool_use","id":"private-tool-id","name":"draft_my_food","input":{
                "name":"Invented granola","brand":null,"size":null,"aliases":["private alias"],"portion":40,"unit":"g",
                "equivalent_amount":null,"equivalent_unit":null,
                "kcal":180,"protein_g":12,"carbs_g":24,"fat_g":0,"values":[],"packaged":false
            }}]""",
        )
        val summary = requireNotNull(reportDraftSummary(blocks))
        assertTrue(summary.contains("Invented granola"))
        assertTrue(summary.contains("Per 40 g"))
        assertTrue(summary.contains("Protein: 12.0 g"))
        assertFalse(summary.contains("private"))
    }
}
