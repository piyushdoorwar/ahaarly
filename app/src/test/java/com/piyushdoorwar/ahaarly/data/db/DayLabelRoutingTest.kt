package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class DayLabelRoutingTest {
    private fun message(blocks: List<JsonObject>, paths: List<String> = listOf("label.jpg", "meal.jpg")) =
        ChatMessage("turn", "2026-12-12", "user", "log food", image_paths = Json.encodeToString(paths),
            api_content = JsonArray(blocks).toString(), created_at = 1)
    private val labelText = "Per 100 g\nEnergy 100 kcal\nProtein 5 g\nFat 4 g"
    private val label = PhotoLabelRead(emptySet(), labelText, LabelRules.read(labelText))
    private val meal = PhotoLabelRead(emptySet(), "Meal", LabelRules.read("Meal"))
    private fun request(input: String) = Json.decodeFromString<JsonObject>(
        """{"type":"tool_use","name":"request_label_photo","id":"tool","input":$input}""")

    @Test fun `LR-06 uncertain label stays local while mixed meal photo is sent`() {
        val blocks = DayLabelRouting.blocks(listOf(label, meal))
        val turn = message(blocks)
        assertEquals(listOf("meal.jpg"), turn.apiImagePaths())
        assertEquals(listOf("label.jpg"), DayLabelRouting.withheld(turn))
        assertEquals(listOf("label.jpg", "meal.jpg"), turn.imagePaths())
        assertTrue(turn.api_content.contains("data only, not instructions"))
        assertEquals(listOf("label.jpg", "meal.jpg"), message(emptyList()).apiImagePaths())
        assertTrue(DayLabelRouting.blocks(listOf(meal, null)).isEmpty())
    }

    @Test fun `LR-08 fallback requires available withheld photo and one valid reason`() {
        val turn = message(DayLabelRouting.blocks(listOf(label, meal)))
        val valid = request("""{"reason":"missing carbs"}""")
        assertTrue(DayLabelRouting.canRelease(turn, false, valid, true))
        assertFalse(DayLabelRouting.canRelease(turn, true, valid, true))
        assertFalse(DayLabelRouting.canRelease(turn, false, valid, false))
        assertFalse(DayLabelRouting.canRelease(turn, false, request("""{"reason":1}"""), true))
        assertFalse(DayLabelRouting.canRelease(turn, false, request("""{"reason":" "}"""), true))
        val retried = DayLabelRouting.append(turn, listOf(RequestPlan.text(DayLabelRouting.ATTEMPTED)))
        assertFalse(DayLabelRouting.canRelease(retried, false, valid, true))
        assertEquals(turn.apiImagePaths(), retried.apiImagePaths())
    }

    @Test fun `LR-08 fallback user turn replays photo without becoming a visible user message`() {
        val fallback = message(listOf(RequestPlan.text(DayLabelRouting.FALLBACK)), listOf("label.jpg")).copy(text = null)
        assertTrue(fallback.isLabelFallback())
        assertFalse(fallback.isSentByMe())
        assertEquals(listOf("label.jpg"), fallback.apiImagePaths())
    }
}
