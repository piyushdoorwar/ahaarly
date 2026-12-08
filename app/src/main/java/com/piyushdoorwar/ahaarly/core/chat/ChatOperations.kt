package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class RequestedAction(
    val type: String,
    val date: String? = null,
    val entry_id: String? = null,
    val message_id: String? = null,
    val query: String? = null,
    val screen: String? = null,
)

@Serializable
data class EntryTarget(val id: String, val label: String)

@Serializable
data class ActionDetails(
    val title: String,
    val text: String? = null,
    val date: String? = null,
    val targets: List<EntryTarget> = emptyList(),
    val explicitCopy: Boolean = false,
    /** SK-21: the screen an `open_screen` action opens. */
    val screen: String? = null,
)

object ChatPayload {
    private val json = Json { ignoreUnknownKeys = true }

    fun editorDraft(input: String): MyFood {
        val raw = json.decodeFromString<EditorDraft>(input)
        require(raw.values.map { it.nutrient }.distinct().size == raw.values.size)
        return MyFood(raw.name, raw.brand, raw.size, raw.aliases, raw.portion, raw.unit,
            raw.equivalent_amount, raw.equivalent_unit, raw.values.associate { it.nutrient to it.amount })
    }

    @Serializable
    private data class EditorDraft(
        val name: String?, val brand: String?, val size: String?, val aliases: List<String>,
        val portion: Double?, val unit: String?, val equivalent_amount: Double?, val equivalent_unit: String?,
        val values: List<Value>,
    )

    @Serializable
    private data class Value(val nutrient: String, val amount: Double)
}
