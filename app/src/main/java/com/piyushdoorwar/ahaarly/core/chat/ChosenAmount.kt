package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.savedServingIssue
import kotlinx.serialization.Serializable

/** CF-21: the amount and unit of a logged entry. */
data class LoggedAmount(val quantity: Double, val unit: String)

/**
 * CF-22: what 1x means on a Select food card, and the chip chosen from it. It is stored only while the
 * card is unsaved and differs from its own 1x (or holds figures I typed), so a chip never compounds.
 */
@Serializable
internal data class ChosenAmount(
    val quantity: Double,
    val values: Map<String, Double>,
    val scale: Double = 1.0,
    val drinkMl: Double? = null,
    /** CF-23: nutrients whose figures I typed; a later change of amount scales them, not the saved food's. */
    val typed: Set<String> = emptySet(),
) {
    val shownQuantity: Double get() = quantity * scale
    val shownValues: Map<String, Double> get() = values.mapValues { finite(it.value * scale) }
    val shownDrinkMl: Double? get() = drinkMl?.let { finite(it * scale) }

    /** The drink can be switched off or its volume edited on the card, so its own 1x follows what is there now. */
    fun withDrink(ml: Double?): ChosenAmount =
        if (ml == shownDrinkMl) this else copy(drinkMl = ml?.let { finite(it / scale) })

    companion object {
        private fun finite(value: Double) = value.takeIf(Double::isFinite) ?: Double.MAX_VALUE

        /** CF-21: the last logged amount while it still passes the CF-23 checks, else the saved serving. */
        fun opening(food: MyFood, last: LoggedAmount?): LoggedAmount? =
            last?.takeIf { savedServingIssue(food, it.quantity, it.unit) == null }?.let { it.copy(unit = it.unit.trim()) }
                ?: food.portion?.let { LoggedAmount(it, food.unit.orEmpty().trim()) }
                    ?.takeIf { savedServingIssue(food, it.quantity, it.unit) == null }

        /**
         * CF-23: the row editor's values after a change of amount or unit, recalculated from the saved [food].
         * [edited] holds what the editor shows now and [opened] what it opened with. A figure typed now stays;
         * one typed earlier ([typedBefore]) scales with the amount.
         */
        fun recalculated(
            food: MyFood, opened: Map<String, Double>, edited: Map<String, Double>, typedBefore: Set<String>,
            from: LoggedAmount, to: LoggedAmount,
        ): Map<String, Double> {
            if (to.quantity == from.quantity && to.unit.trim() == from.unit.trim()) return edited
            val ratio = food.portionRatio(to.quantity, to.unit.trim()) ?: return edited
            val change = food.portionRatio(from.quantity, from.unit.trim())?.let { ratio / it }
            val required = NutrientCatalog.required.map { it.key }.toSet()
            return buildMap {
                edited.forEach { (key, value) ->
                    val saved = food.nutrients[key]
                    when {
                        value != opened[key] -> put(key, value)
                        key !in typedBefore && saved != null -> put(key, finite(saved * ratio))
                        // The saved food no longer reports this one, so it is unknown again.
                        key !in typedBefore && key !in required -> Unit
                        else -> put(key, change?.let { finite(value * it) } ?: value)
                    }
                }
                food.nutrients.forEach { (key, saved) -> if (key !in opened && key !in edited) put(key, finite(saved * ratio)) }
            }
        }

        /**
         * CF-22, CF-23: the volume of the linked drink after the same change. Null when it cannot be told, so the
         * caller keeps its own rule. [food] is null once the saved food was deleted.
         */
        fun drinkMl(food: MyFood?, ml: Double, from: LoggedAmount, to: LoggedAmount): Double? {
            if (to.quantity == from.quantity && to.unit.trim() == from.unit.trim()) return ml
            if (food == null) return if (to.unit.trim() == from.unit.trim() && from.quantity > 0) finite(ml * (to.quantity / from.quantity)) else null
            if (ml == food.volumeMl(from.quantity, from.unit)) food.volumeMl(to.quantity, to.unit)?.let { return it }
            val before = food.portionRatio(from.quantity, from.unit.trim()) ?: return null
            return food.portionRatio(to.quantity, to.unit.trim())?.let { finite(ml * (it / before)) }
        }
    }
}
