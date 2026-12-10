package com.piyushdoorwar.ahaarly.core.model

import kotlin.math.abs
import kotlinx.serialization.Serializable

@Serializable
data class LoggedFoodSeed(val eaten: MyFood, val sourceText: List<String> = emptyList(), val actionId: String? = null) {
    /** MF-14: compare quantities using a common unit or a known equivalent on either portion. */
    fun expectedValues(draft: MyFood): Map<String, Double>? {
        val eatenUnit = eaten.unit ?: return null
        val eatenAmount = eaten.portion ?: return null
        val portionUnit = draft.unit ?: return null
        val portionAmount = draft.portion ?: return null
        val viaReferenceEquivalent = draft.equivalent_amount?.let { amount ->
            draft.equivalent_unit?.let { unit -> eaten.portionRatio(amount, unit, allowNamedServing = false) }
        }
        val viaLoggedEquivalent = eaten.equivalent_amount?.let { amount ->
            eaten.equivalent_unit?.let { unit -> draft.portionRatio(amount, unit, allowNamedServing = false)?.let { 1 / it } }
        }
        val ratio = viaReferenceEquivalent ?: viaLoggedEquivalent
            ?: eaten.portionRatio(portionAmount, portionUnit, allowNamedServing = false)
            ?: draft.portionRatio(eatenAmount, eatenUnit, allowNamedServing = false)?.let { 1 / it }
            ?: return null
        return eaten.nutrients.mapValues { (_, value) -> value * ratio }.takeIf { values -> values.values.all(Double::isFinite) }
    }

    fun differences(draft: MyFood): Map<String, Double> = expectedValues(draft).orEmpty().filter { (key, expected) ->
        val actual = draft.nutrients[key] ?: return@filter false
        if (expected == 0.0) actual != 0.0 else abs(actual - expected) > maxOf(expected * 0.02, 0.5)
    }

    fun problems(draft: MyFood): List<String> = buildList {
        for (key in eaten.nutrients.keys - draft.nutrients.keys) add("values.$key: carry the logged value, scaled")
        if (expectedValues(draft) == null || draft.needsEquivalent) {
            add("ask the user for the weight or volume of ${draft.claudeServing}")
        }
        if (!eaten.brand.isNullOrBlank() && draft.brand.isNullOrBlank()) add("brand: keep the logged brand or ask what was on the label")
        if (!eaten.size.isNullOrBlank() && draft.size.isNullOrBlank()) add("size: keep the logged size or ask what was on the label")
    }
}

internal fun permitsLabelValues(
    draft: MyFood, rejected: MyFood?, differences: Map<String, Double>, reply: String, hasSourceEvidence: Boolean,
): Boolean {
    if (rejected != draft || !hasSourceEvidence) return false
    val why = " ${folded(reply)} "
    if (!LABEL_EVIDENCE.containsMatchIn(why)) return false
    return differences.keys.all { key ->
        listOfNotNull(NutrientCatalog[key]?.label, key, if (key == "kcal") "calories" else null)
            .map(::folded).any { " $it " in why }
    }
}

internal fun mentionsNutritionLabel(text: String): Boolean = LABEL_EVIDENCE.containsMatchIn(folded(text))

private val LABEL_EVIDENCE = Regex("\\b(label|nutrition facts|nutrition panel|packaging)\\b")
