package com.piyushdoorwar.ahaarly.ui.day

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
