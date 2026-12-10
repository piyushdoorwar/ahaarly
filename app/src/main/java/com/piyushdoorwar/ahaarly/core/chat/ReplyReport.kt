package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.Serializable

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
    fun valid(): Boolean = reply.isNotBlank() && reply.length <= 65536 &&
        reason in ReplyReportReasons.keys && comment.orEmpty().length <= 500 &&
        listOf(reply, comment, model, promptVersion, appVersion).none {
            it?.contains("sk-" + "ant-", ignoreCase = true) == true
        }
}

internal val ReplyReportReasons = linkedMapOf(
    "offensive" to "Offensive or harmful",
    "unsafe_health" to "Unsafe health advice",
    "misleading" to "Wrong or misleading",
    "other" to "Other",
)

internal fun reportText(text: String?, choice: String?, foods: List<String>, drinks: List<String>): String =
    (listOfNotNull(text, choice) + foods + drinks).filter(String::isNotBlank).distinct().joinToString("\n")
