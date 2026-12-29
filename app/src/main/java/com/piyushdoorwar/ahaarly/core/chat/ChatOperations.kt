package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class RequestedAction(
    val type: String,
    val date: String? = null,
    val entry_id: String? = null,
    val message_id: String? = null,
    val query: String? = null,
    val screen: String? = null,
    val name: String? = null,
    /** SK-68: edit_drink only. */
    val volume_ml: Double? = null,
    val food_date: String? = null,
    val consumed_at_local: String? = null,
)

@Serializable
data class EntryTarget(
    val id: String, val label: String, val item: String? = null, val meal: String? = null, val energy: String? = null,
    /** SK-68: the target is a row of the drink log, not a food. */
    val drink: Boolean = false,
)

@Serializable
data class ActionDetails(
    val title: String,
    val text: String? = null,
    val date: String? = null,
    val targets: List<EntryTarget> = emptyList(),
    val explicitCopy: Boolean = false,
    /** SK-21: the screen an `open_screen` action opens. */
    val screen: String? = null,
    val savedFood: MyFood? = null,
    val logTotal: String? = null,
    /** SK-67: "Fluids 1,450 mL" under a day's foods. */
    val fluids: String? = null,
    val drinkChange: DrinkChange? = null,
)

object ChatPayload {
    private val json = Json { ignoreUnknownKeys = true }

    /** SK-41: a My Foods turn can ask one choice or supply one draft. */
    internal fun editorReply(calls: List<JsonObject>, allowIncompleteCapture: Boolean = false): MyFood? {
        if (calls.isEmpty()) return null
        validateTerminalCalls(calls, setOf(RequestPlan.MY_FOOD_TOOL, ChoiceQuestion.TOOL)).requireValid()
        val call = calls.single()
        val name = (call["name"] as? JsonPrimitive)?.contentOrNull
        val input = requireNotNull(call["input"] as? JsonObject) { "$name: provide tool input" }
        return when (name) {
            RequestPlan.MY_FOOD_TOOL -> editorDraft(input.toString(), allowIncompleteCapture)
            ChoiceQuestion.TOOL -> {
                ChoiceQuestion.parse(input.toString())
                null
            }
            else -> throw IllegalArgumentException("Use draft_my_food or ask_choice in My Foods.")
        }
    }

    /** SK-15..SK-17: the draft as an editable food; throws with reasons Claude can act on. */
    fun editorDraft(input: String, allowIncompleteCapture: Boolean = false): MyFood {
        val raw = json.decodeFromString<EditorDraft>(input)
        // PK-13/14: a partial packaged capture can populate the gap checklist but is never saveable as-is.
        val errors = draftErrors(raw, allowIncompleteCapture && raw.packaged == true)
        if (errors.isNotEmpty()) throw SkillRejected(errors)
        val core = raw.core().mapNotNull { (key, value) -> value?.let { key to it } }
        return MyFood(raw.name?.trim()?.ifBlank { null }, raw.brand?.trim()?.ifBlank { null }, raw.size?.trim()?.ifBlank { null }, raw.aliases,
            raw.portion, raw.unit?.trim(), raw.equivalent_amount, raw.equivalent_unit,
            raw.values.associate { it.nutrient to it.amount } + core,
            source = when (raw.capture_source) {
                "label_photo" -> MyFoodSource.LABEL_PHOTO
                "manual" -> MyFoodSource.MANUAL
                else -> MyFoodSource.AI_ESTIMATE
            }, counts_in_hydration = raw.counts_as_fluid)
    }

    /** SK-16: every missing essential, named by field. Zero is valid; null is not. */
    private fun draftErrors(raw: EditorDraft, incompleteCapture: Boolean): List<SkillIssue> = buildList {
        val at = "draft_my_food"
        fun issue(code: String, field: String, reason: String) =
            add(SkillIssue(code, if (field.isEmpty()) at else "$at.$field", reason))
        if (!incompleteCapture && raw.name.isNullOrBlank()) issue("missing_name", "name", "missing")
        if (raw.portion == null || !raw.portion.isFinite() || raw.portion <= 0)
            issue("invalid_portion", "portion", "must be above 0")
        if (raw.unit.isNullOrBlank()) issue("missing_unit", "unit", "missing")
        raw.core().filter { (_, value) -> value == null && !incompleteCapture }.forEach { (key, _) ->
            issue("missing_nutrient", key, "missing; read it from the label or ask the user")
        }
        val values = raw.values.map { it.nutrient to it.amount } + raw.core().mapNotNull { (key, value) -> value?.let { key to it } }
        values.distinct().forEach { (key, value) ->
            val nutrient = com.piyushdoorwar.ahaarly.core.model.NutrientCatalog[key]
            if (nutrient == null) issue("unknown_nutrient", "values.$key", "unknown nutrient")
            else if (!value.isFinite() || value !in 0.0..nutrient.max)
                issue("invalid_nutrient", "values.$key", "numbers must be finite, not negative and within the supported range")
        }
        if (raw.values.map { it.nutrient }.distinct().size != raw.values.size)
            issue("duplicate_nutrient", "values", "each nutrient once")
        if (raw.packaged == true && !incompleteCapture) {
            if (raw.brand.isNullOrBlank()) issue("missing_brand", "brand", "required for a packaged product; read it from the pack or ask")
            if (raw.size.isNullOrBlank()) issue("missing_size", "size", "required for a packaged product; read it from the pack or ask")
        }
    }

    @Serializable
    private data class EditorDraft(
        val capture_source: String? = null,
        val name: String?, val brand: String?, val size: String?, val aliases: List<String>,
        val portion: Double?, val unit: String?, val equivalent_amount: Double?, val equivalent_unit: String?,
        val values: List<Value>,
        val kcal: Double? = null, val protein_g: Double? = null, val carbs_g: Double? = null, val fat_g: Double? = null,
        val packaged: Boolean? = null,
        /** SK-65: Claude's DH-34 classification; null when it cannot tell. */
        val counts_as_fluid: Boolean? = null,
    ) {
        /** The four required values; one given only in `values` still counts. */
        fun core(): List<Pair<String, Double?>> = listOf("kcal" to kcal, "protein_g" to protein_g, "carbs_g" to carbs_g, "fat_g" to fat_g)
            .map { (key, value) -> key to (value ?: values.firstOrNull { it.nutrient == key }?.amount) }
    }

    @Serializable
    private data class Value(val nutrient: String, val amount: Double)
}
