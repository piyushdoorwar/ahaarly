package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * CL-08a: the API's pairing rule for tool calls. Each `tool_result` sits at the start of the
 * user message right after the assistant message that holds its `tool_use`, and every
 * `tool_use` is answered there. One unpaired block makes the API reject the whole request.
 *
 * [problems] names what the API would reject (positions and tool IDs only, never content,
 * CL-15). [repair] is the last guard before a request is sent, so a chat saved in a broken
 * order still works: it never touches an assistant message.
 */
object ToolPairing {
    const val NO_RESULT = "No result was recorded for this call."
    const val OMITTED = "[earlier tool result omitted]"

    fun problems(messages: List<JsonObject>): List<String> {
        val found = mutableListOf<String>()
        messages.forEachIndexed { index, message ->
            val blocks = message.blocks()
            if (message.role() == "assistant") {
                val calls = blocks.toolUseIds()
                if (calls.isEmpty()) return@forEachIndexed
                val next = messages.getOrNull(index + 1)
                // A request may end on an assistant message only as a prefill; an open call there is not sent.
                if (next == null) return@forEachIndexed
                val answered = if (next.role() == "user") next.blocks().mapNotNull { it.resultId() }.toSet() else emptySet()
                calls.filterNot { it in answered }.forEach {
                    found += "messages.$index: tool_use $it has no tool_result in the next message"
                }
            } else {
                val previous = messages.getOrNull(index - 1)
                val allowed = if (previous?.role() == "assistant") previous.blocks().toolUseIds().toSet() else emptySet()
                val seen = mutableSetOf<String>()
                var other = false
                blocks.forEachIndexed { at, block ->
                    val id = block.resultId()
                    if (id == null) {
                        other = true
                        return@forEachIndexed
                    }
                    when {
                        id !in allowed -> found += "messages.$index.content.$at: tool_result $id has no tool_use in the previous message"
                        !seen.add(id) -> found += "messages.$index.content.$at: tool_result $id is repeated"
                        other -> found += "messages.$index.content.$at: tool_result $id comes after other content"
                    }
                }
                if (blocks.isEmpty()) found += "messages.$index: empty content"
            }
        }
        return found
    }

    /** Drops unpaired results, answers open calls with an `is_error` result and puts results first. */
    fun repair(messages: List<JsonObject>): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        messages.forEachIndexed { index, message ->
            if (message.role() == "assistant") {
                out += message
                val calls = message.blocks().toolUseIds()
                val next = messages.getOrNull(index + 1)
                if (calls.isNotEmpty() && next != null && next.role() != "user") {
                    out += buildJsonObject {
                        put("role", "user")
                        put("content", JsonArray(calls.map(::missing)))
                    }
                }
                return@forEachIndexed
            }
            val previous = messages.getOrNull(index - 1)
            val calls = if (previous?.role() == "assistant") previous.blocks().toolUseIds() else emptyList()
            val blocks = message.blocks()
            val byId = linkedMapOf<String, JsonElement>()
            blocks.forEach { block -> block.resultId()?.takeIf { it in calls }?.let { byId.putIfAbsent(it, block) } }
            val rest = blocks.filter { it.resultId() == null }
            val results = calls.map { byId[it] ?: missing(it) }
            val content = (results + rest).ifEmpty { listOf(RequestPlan.text(OMITTED)) }
            out += if (content == blocks && message["content"] is JsonArray) message
                else JsonObject(message + ("content" to JsonArray(content)))
        }
        return out
    }

    private fun missing(id: String): JsonObject = buildJsonObject {
        put("type", "tool_result")
        put("tool_use_id", id)
        put("content", NO_RESULT)
        put("is_error", true)
    }

    private fun JsonObject.role(): String? = (this["role"] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.blocks(): List<JsonElement> = when (val content = this["content"]) {
        is JsonArray -> content
        is JsonPrimitive -> content.contentOrNull?.let { listOf(RequestPlan.text(it)) }.orEmpty()
        else -> emptyList()
    }

    private fun List<JsonElement>.toolUseIds(): List<String> = mapNotNull { block ->
        (block as? JsonObject)?.takeIf { it.field("type") == "tool_use" }?.field("id")
    }.distinct()

    private fun JsonElement.resultId(): String? =
        (this as? JsonObject)?.takeIf { it.field("type") == "tool_result" }?.field("tool_use_id")

    private fun JsonObject.field(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
