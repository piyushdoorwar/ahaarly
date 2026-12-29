package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog

/** CF-03: scale the existing estimates, preserving values the user explicitly changed. */
internal fun scaleValues(
    original: Map<String, Double>, edited: Map<String, Double>, oldQuantity: Double, quantity: Double, enabled: Boolean,
): Map<String, Double> {
    if (!enabled || oldQuantity <= 0 || oldQuantity == quantity) return edited
    val ratio = quantity / oldQuantity
    return edited.mapValues { (key, value) ->
        if (value == original[key]) (value * ratio).takeIf(Double::isFinite) ?: Double.MAX_VALUE else value
    }
}

/**
 * CF-03: the editor shows rounded text (ND-04). A field whose text is untouched keeps its stored value, so
 * 162.75 kcal shown as 163 still scales with the quantity and is not saved as 163.
 */
internal fun editedValues(
    original: Map<String, Double>, texts: Map<String, String>, parsed: Map<String, Double?>,
): Map<String, Double> = parsed.mapNotNull { (key, value) ->
    val stored = original[key]
    when {
        value == null -> null
        stored != null && texts[key] == Numbers.editable(stored, NutrientCatalog[key]?.unit?.symbol) -> key to stored
        else -> key to value
    }
}.toMap()

/** CF-19: Claude's note describes the amount it assumed, so another quantity or unit drops it. */
internal fun noteAfterEdit(note: String?, oldQuantity: Double, oldUnit: String, quantity: Double, unit: String): String? =
    note.takeIf { quantity == oldQuantity && unit.trim() == oldUnit.trim() }
