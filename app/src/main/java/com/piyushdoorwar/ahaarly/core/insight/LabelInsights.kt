package com.piyushdoorwar.ahaarly.core.insight

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.floor

/** Only explicitly identified pack data is eligible (LI-01). */
enum class InsightOrigin { CATALOG, PACK_LABEL, BARCODE_LINKED_SAVED, AI_ESTIMATE, UNKNOWN }

data class InsightInput(
    val origin: InsightOrigin,
    val basis: String,
    val nutrients: Map<String, Double>,
    // Null means values are already per 100. Otherwise this is the stored serving in basis units.
    val storedServing: Double? = null,
    // Only the printed pack serving, never the amount being logged.
    val printedServing: Double? = null,
)

data class InsightLabel(
    val id: String,
    val label: String,
    val kind: String,
    val rule: String,
    val value: Double,
    val limit: Double,
    val unit: String,
    val energyPercent: Int?,
    val per100: Double,
    val serving: Double?,
    val source: String,
)

data class InsightResult(
    val ruleset: String,
    val labels: List<InsightLabel>,
    val notChecked: List<String>,
    val inconsistent: List<String>,
)

/** LI-01..09, LI-15..16. A deterministic local runner, with no persistence or network. */
object LabelInsights {
    @Serializable
    private data class Ruleset(val ruleset: String, val rules: List<Rule>)

    @Serializable
    private data class Rule(
        val id: String, val label: String, val kind: String, val key: String,
        val unit: String, val food: Double, val drink: Double,
        val foodPortion: Double? = null, val drinkPortion: Double? = null,
        val inclusive: Boolean = false, val factor: Double? = null,
        val scale: Double = 1.0, val source: String,
    )

    private val definition = checkNotNull(LabelInsights::class.java.getResourceAsStream("/LI-2026-1.json"))
        .bufferedReader().use { Json.decodeFromString<Ruleset>(it.readText()) }

    data class Threshold(
        val label: String, val kind: String, val food: Double, val drink: Double,
        val foodPortion: Double?, val drinkPortion: Double?, val inclusive: Boolean, val unit: String,
    )

    val rulesetId: String get() = definition.ruleset
    fun thresholds(): List<Threshold> = definition.rules.map {
        Threshold(it.label, it.kind, it.food, it.drink, it.foodPortion, it.drinkPortion, it.inclusive, it.unit)
    }

    /** Null means ineligible, distinct from an eligible food with no labels. */
    fun evaluate(input: InsightInput): InsightResult? {
        if (input.origin == InsightOrigin.AI_ESTIMATE || input.origin == InsightOrigin.UNKNOWN) return null
        if (input.basis != "g" && input.basis != "ml") return null
        val serving = input.storedServing
        if (serving != null && (!serving.isFinite() || serving <= 0)) return null
        val scale = if (serving == null) 1.0 else 100.0 / serving
        val values = input.nutrients.mapValues { (_, value) -> value * scale }
            .filterValues { it.isFinite() && it >= 0 }
        val inconsistent = linkedSetOf<String>()
        for ((parent, child) in listOf("fat_g" to "saturated_fat", "carbs_g" to "sugar")) {
            val p = values[parent]
            val c = values[child]
            if (p != null && c != null && c > p) {
                inconsistent.add(parent)
                inconsistent.add(child)
            }
        }
        val drink = input.basis == "ml"
        val printed = input.printedServing?.takeIf { it.isFinite() && it > (if (drink) 150.0 else 100.0) }
        val labels = mutableListOf<InsightLabel>()
        val missing = mutableListOf<String>()
        for (rule in definition.rules) {
            val raw = values[rule.key]
            if (raw == null) { missing.add(rule.key); continue }
            if (rule.key in inconsistent) continue
            val amount = raw * rule.scale
            val threshold = if (drink) rule.drink else rule.food
            val portionThreshold = if (drink) rule.drinkPortion else rule.foodPortion
            val portionAmount = printed?.let { amount * it / 100.0 }
            val per100Fires = if (rule.inclusive) amount >= threshold else amount > threshold
            val portionFires = portionThreshold != null && portionAmount != null && portionAmount > portionThreshold
            if (!per100Fires && !portionFires) continue
            val energy = values["kcal"]
            val factor = rule.factor
            val percent = if (energy != null && energy >= 20.0 && factor != null) {
                val ratio = raw * factor / energy * 100.0
                if (ratio in 0.0..100.0) floor(ratio + 0.5).toInt() else null
            } else null
            // Prefer the per-100 rule when both fire; the sheet can still show the printed amount.
            labels.add(InsightLabel(rule.id, rule.label, rule.kind,
                if (per100Fires) "per_100" else "portion",
                if (per100Fires) amount else checkNotNull(portionAmount),
                if (per100Fires) threshold else checkNotNull(portionThreshold),
                rule.unit, percent, amount,
                if (per100Fires) null else printed, rule.source))
        }
        return InsightResult(definition.ruleset, labels, missing, inconsistent.toList())
    }
}
