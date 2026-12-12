package com.piyushdoorwar.ahaarly.claude

import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * CL-09b: a request-only, opt-in evaluation candidate. The ordinary app always uses
 * its existing replay. A fixture caller must independently establish that the next
 * question does not depend on the older photographs. No heuristic guesses intent.
 */
internal object ReplayHistoryCandidate {
    internal data class Selection(val messages: List<JsonObjectMessage>, val omittedPhotos: Int)

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    fun select(full: List<JsonObjectMessage>, independentContextForEvaluation: Boolean = false): Selection {
        val unchanged = Selection(full, 0)
        if (!independentContextForEvaluation || full.size < 5) return unchanged
        val objects = full.map { message ->
            (runCatching { Json.parseToJsonElement(message.json) }.getOrNull() as? JsonObject) ?: return unchanged
        }
        val blocks = objects.map { message ->
            if (message.string("role") !in setOf("user", "assistant")) return unchanged
            val content = message["content"] as? JsonArray ?: return unchanged
            if (content.isEmpty() || content.any { it !is JsonObject }) return unchanged
            content.filterIsInstance<JsonObject>()
        }
        // Retain the exact replay whenever signed thinking or an unfamiliar block is present.
        // Tool/result blocks are never rewritten, even when they contain nested images.
        if (blocks.flatten().any { it.string("type") !in setOf("text", "image", "tool_use", "tool_result") })
            return unchanged
        if (objects.last().string("role") != "user") return unchanged
        val userTurns = objects.indices.filter { i ->
            objects[i].string("role") == "user" && blocks[i].any { it.string("type") in setOf("text", "image") }
        }
        if (userTurns.size < 3 || userTurns.last() != objects.lastIndex) return unchanged
        val protectedFrom = userTurns[userTurns.size - 2]
        var omitted = 0
        val reduced = full.mapIndexed { i, original ->
            val content = blocks[i]
            // Only an old user photo in a text-backed exchange followed immediately
            // by a text-only assistant reply. Never touch a tool-bearing exchange.
            if (i >= protectedFrom || i + 1 >= protectedFrom ||
                objects[i].string("role") != "user" || objects[i + 1].string("role") != "assistant" ||
                content.any { it.string("type") !in setOf("text", "image") } ||
                content.none { it.string("type") == "text" && !it.string("text").isNullOrBlank() } ||
                blocks[i + 1].any { it.string("type") != "text" } ||
                content.none { it.string("type") == "image" }) original
            else {
                val replaced = content.map { block ->
                    if (block.string("type") == "image") {
                        omitted++
                        RequestPlan.text("[Earlier photograph omitted from this evaluation request; local photo unchanged.]")
                    } else block
                }
                JsonObjectMessage(JsonObject(objects[i] + ("content" to JsonArray(replaced))).toString())
            }
        }
        return if (omitted == 0) unchanged else Selection(reduced, omitted)
    }
}
