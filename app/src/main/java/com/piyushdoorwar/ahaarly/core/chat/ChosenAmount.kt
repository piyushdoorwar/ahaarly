package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.savedServingIssue
import com.piyushdoorwar.ahaarly.core.model.unitVolumeMl
import com.piyushdoorwar.ahaarly.core.plan.PlanEdit
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.Serializable

/** CF-21: the amount and unit of a logged entry. */
data class LoggedAmount(val quantity: Double, val unit: String)

/**
 * CF-22: the amount a Select food card opened with, which is always its 1x, and how many times that the
 * card shows now. It is stored from the first change until the card leaves, so a chip never compounds.
 */
@Serializable
internal data class ChosenAmount(
    val quantity: Double,
    val values: Map<String, Double>,
    /** The amount on the card as a multiple of the opening one; a typed amount can be any multiple. */
    val scale: Double = 1.0,
    val drinkMl: Double? = null,
    /** CF-23: nutrients whose figures I typed; a later change of amount scales them, not the saved food's. */
    val typed: Set<String> = emptySet(),
    /** The opening unit. Cards changed before it was stored keep the unit they show. */
    val unit: String? = null,
    /** False when the card shows a unit that cannot be compared with the opening one. */
    val comparable: Boolean = true,
) {
    /** The selected chip, or null when the amount on the card equals none of them. */
    val chip: Double? get() = if (comparable) PlanEdit.scales.firstOrNull { close(it, scale) } else null
    val shownQuantity: Double get() = quantity * scale
    val shownValues: Map<String, Double> get() = values.mapValues { finite(it.value * scale) }
    val shownDrinkMl: Double? get() = drinkMl?.let { finite(it * scale) }

    /** The drink can be switched off or its volume edited on the card, so its own 1x follows what is there now. */
    fun withDrink(ml: Double?): ChosenAmount = when {
        ml == null -> copy(drinkMl = null)
        drinkMl != null && (!comparable || close(ml, drinkMl * scale)) -> this
        else -> copy(drinkMl = if (comparable) finite(ml / scale) else ml)
    }

    /** A chip: that multiple of the opening amount, in its opening unit. */
    fun at(option: Double): ChosenAmount = copy(scale = option, comparable = true)

    /**
     * CF-22: the card after an edit [from] one amount [to] another, now showing [shown]. The opening amount stays.
     * A figure in [typedNow] is mine at the new amount, so its 1x follows it. [food] is null once it was deleted.
     */
    fun edited(food: MyFood?, from: LoggedAmount, to: LoggedAmount, shown: Map<String, Double>, typedNow: Set<String>): ChosenAmount {
        val opening = unit ?: from.unit
        val moved = when {
            to.quantity == from.quantity && sameUnit(to.unit, from.unit) -> this
            sameUnit(to.unit, opening) -> copy(scale = to.quantity / quantity, comparable = true)
            else -> {
                val ratio = food?.portionRatio(to.quantity, to.unit.trim())
                val one = food?.portionRatio(quantity, opening.trim())
                if (ratio != null && one != null) copy(scale = ratio / one, comparable = true)
                // CF-23: without the saved food the amount alone scales.
                else copy(scale = scale * (to.quantity / from.quantity), comparable = comparable && sameUnit(to.unit, from.unit))
            }
        }
        return moved.copy(unit = opening, typed = typed + typedNow).withValues(shown)
    }

    /** The 1x figures behind what the card shows; an untouched one keeps its exact opening value. */
    fun withValues(shown: Map<String, Double>): ChosenAmount = copy(values = shown.mapValues { (key, value) ->
        val one = values[key]
        if (one != null && (close(value, one * scale) || !comparable && key !in typed)) one else finite(value / scale)
    })

    companion object {
        private fun finite(value: Double) = value.takeIf(Double::isFinite) ?: Double.MAX_VALUE
        internal fun close(a: Double, b: Double) = abs(a - b) <= 1e-9 * max(abs(a), abs(b))
        internal fun sameUnit(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

        /** CF-24: the food's own line already says this volume ("500 ml"), so the hydration line need not. */
        fun volumeOnFoodLine(quantity: Double, unit: String, ml: Double): Boolean =
            unitVolumeMl(quantity, unit)?.let { close(it, ml) } == true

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
