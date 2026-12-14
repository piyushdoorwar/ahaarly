package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** RP-02/03: only the explicitly previewed reply and metadata, no message/chat IDs or raw tool blocks. */
@Serializable
internal data class ReplyReportPayload(
    val id: String,
    val reply: String,
    val reason: String,
    val comment: String?,
    val model: String?,
    val promptVersion: String?,
    val appVersion: String,
) {
    /** RP-03: known credentials must never appear anywhere in the report body. */
    fun containsCredential(value: String?): Boolean = !value.isNullOrBlank() &&
        listOf(id, reply, reason, comment, model, promptVersion, appVersion).any { it?.contains(value) == true }

    fun valid(): Boolean = reply.isNotBlank() && reply.length <= 65536 &&
        reason in ReplyReportReasons.keys && comment.orEmpty().length <= 500 &&
        listOf(reply, comment, model, promptVersion, appVersion).none {
            it?.contains("sk-" + "ant-", ignoreCase = true) == true
        }
}

/** LK-27: why Send report is off, from the same gate as valid(). */
internal fun ReplyReportPayload.sendBlocker(): String? = when {
    reason !in ReplyReportReasons.keys -> "Choose a reason to send this report."
    !valid() -> "This report is too long or contains credentials and cannot be sent."
    else -> null
}

internal val ReplyReportReasons = linkedMapOf(
    "offensive" to "Offensive or harmful",
    "unsafe_health" to "Unsafe health advice",
    "misleading" to "Wrong or misleading",
    "other" to "Other",
)

internal fun reportText(text: String?, choice: String?, foods: List<String>, drinks: List<String>): String =
    (listOfNotNull(text, choice) + foods + drinks).filter(String::isNotBlank).distinct().joinToString("\n")

internal fun reportDraftSummary(blocks: JsonArray): String? {
    val tool = blocks.filterIsInstance<JsonObject>()
        .singleOrNull { it["name"] == JsonPrimitive(RequestPlan.MY_FOOD_TOOL) } ?: return null
    val draft = runCatching { ChatPayload.editorReply(listOf(tool)) }.getOrNull() ?: return null
    return buildList {
        add(draft.label)
        add("Per ${draft.serving}")
        NutrientCatalog.all.forEach { nutrient ->
            draft.nutrients[nutrient.key]?.let { add("${nutrient.label}: $it ${nutrient.unit.symbol}") }
        }
    }.joinToString("\n")
}
