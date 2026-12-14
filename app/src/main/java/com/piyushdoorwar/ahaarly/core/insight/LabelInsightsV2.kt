package com.piyushdoorwar.ahaarly.core.insight

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.floor
import java.math.BigDecimal

/** LI-24/25: candidate only; callers must supply evidence-backed classification, not infer from basis. */
enum class InsightClassification { FOOD, DRINK, EDIBLE_OIL_FAT, SPECIAL_PURPOSE, UNKNOWN }

data class InsightCheck(val id: String, val outcome: String, val reason: String? = null)
data class InsightV2Result(
    val ruleset: String,
    val labels: List<InsightLabel>,
    val checks: List<InsightCheck>,
    val suppressed: List<InsightLabel>,
)

object LabelInsightsV2 {
    @Serializable private data class Definition(val ruleset: String, val proteinReferenceG: Double, val rules: List<Rule>)
    @Serializable private data class Rule(
        val id: String, val label: String, val kind: String, val key: String, val unit: String,
        val food: Double, val drink: Double, val comparison: String, val source: String,
        val foodPortion: Double? = null, val drinkPortion: Double? = null,
        val factor: Double? = null, val scale: Double = 1.0, val excludeOilFat: Boolean = false,
        val supersededBy: String? = null, val energyMaxPercent: Double? = null,
    )
    private val definition = checkNotNull(javaClass.getResourceAsStream("/LI-2026-2.json"))
        .bufferedReader().use { Json.decodeFromString<Definition>(it.readText()) }
    val rulesetId: String get() = definition.ruleset

    data class Threshold(val id: String, val label: String, val kind: String, val comparison: String,
        val food: Double, val drink: Double, val unit: String, val foodPortion: Double?,
        val drinkPortion: Double?, val energyMaxPercent: Double?, val source: String)
    fun thresholds(): List<Threshold> = definition.rules.map {
        Threshold(it.id, it.label, it.kind, it.comparison, it.food * it.scale, it.drink * it.scale, it.unit,
            it.foodPortion?.times(it.scale), it.drinkPortion?.times(it.scale), it.energyMaxPercent, it.source)
    }

    fun evaluate(input: InsightInput, classification: InsightClassification, verified: Boolean): InsightV2Result? {
        if (!verified || input.origin in setOf(InsightOrigin.AI_ESTIMATE, InsightOrigin.UNKNOWN) ||
            classification == InsightClassification.SPECIAL_PURPOSE) return null
        val serving = input.storedServing
        if (serving != null && (!serving.isFinite() || serving <= 0)) return null
        val drink = classification == InsightClassification.DRINK
        val compatible = classification != InsightClassification.UNKNOWN &&
            input.basis == (if (drink) "ml" else "g")
        fun decimal(value: Double) = BigDecimal.valueOf(value)
        val basisAmount = decimal(serving ?: 100.0)
        val hundred = decimal(100.0)
        val scale = if (serving == null) 1.0 else 100.0 / serving
        val values = input.nutrients.mapValues { (_, v) -> v * scale }.filterValues { it.isFinite() && it >= 0 }
        val inconsistent = mutableSetOf<String>()
        for ((parent, child) in listOf("fat_g" to "saturated_fat", "carbs_g" to "sugar")) {
            val p = values[parent]; val c = values[child]
            if (p != null && c != null && c > p) { inconsistent.add(parent); inconsistent.add(child) }
        }
        val printed = input.printedServing?.takeIf { it.isFinite() && it > (if (drink) 150.0 else 100.0) }
        val labels = mutableListOf<InsightLabel>()
        val suppressed = mutableListOf<InsightLabel>()
        val checks = mutableListOf<InsightCheck>()
        for (rule in definition.rules) {
            fun check(outcome: String, reason: String? = null) { checks.add(InsightCheck(rule.id, outcome, reason)) }
            if (rule.excludeOilFat && classification == InsightClassification.EDIBLE_OIL_FAT) {
                check("not_applicable", "edible_oil_fat"); continue
            }
            if (!compatible) { check("not_checked", "classification_or_basis"); continue }
            val raw = values[rule.key]
            if (raw == null || rule.key in inconsistent) { check("not_checked", rule.key); continue }
            val limit = if (drink) rule.drink else rule.food
            val portionLimit = if (drink) rule.drinkPortion else rule.foodPortion
            val portion = printed?.let { raw * it / 100.0 }?.takeIf { it.isFinite() }
            val energy = values["kcal"]
            val factor = rule.factor
            val energyMax = rule.energyMaxPercent
            if (energyMax != null && (energy == null || energy <= 0 || factor == null)) {
                check("not_checked", "kcal"); continue
            }
            val original = decimal(input.nutrients.getValue(rule.key))
            val comparison = (original * hundred).compareTo(decimal(limit) * basisAmount)
            val per100 = when (rule.comparison) {
                "gt" -> comparison > 0
                "gte" -> comparison >= 0
                "lte" -> comparison <= 0
                else -> error("Unknown comparator")
            } && (energyMax == null || original * decimal(checkNotNull(factor)) * hundred <= decimal(energyMax) * decimal(input.nutrients.getValue("kcal")))
            val byPortion = portion != null && portionLimit != null && printed != null &&
                original * decimal(printed) > decimal(portionLimit) * basisAmount
            if (!per100 && !byPortion) { check("does_not_apply"); continue }
            val percent = if (energy != null && energy >= 20 && factor != null) {
                val ratio = raw * factor / energy * 100.0
                if (ratio in 0.0..100.0) floor(ratio + 0.5).toInt() else null
            } else null
            val label = InsightLabel(rule.id, rule.label, rule.kind, if (per100) "per_100" else "portion",
                (if (per100) raw else checkNotNull(portion)) * rule.scale,
                (if (per100) limit else checkNotNull(portionLimit)) * rule.scale,
                rule.unit, percent, raw * rule.scale, if (per100) null else printed, rule.source)
            if (labels.any { it.id == rule.supersededBy }) {
                suppressed.add(label); check("suppressed", rule.supersededBy)
            } else { labels.add(label); check("applies") }
        }
        return InsightV2Result(definition.ruleset, labels.toList(), checks.toList(), suppressed.toList())
    }
}
