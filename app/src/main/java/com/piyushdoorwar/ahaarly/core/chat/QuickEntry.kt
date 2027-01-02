package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

internal sealed interface QuickItem {
    val name: String
    val time: LocalTime?
    data class Water(val ml: Double, override val time: LocalTime? = null) : QuickItem { override val name = "Water" }
    data class Food(override val name: String, val amount: Double, val unit: String, val meal: MealType,
        val values: Map<String, Double>, val saved: FoodReference? = null, override val time: LocalTime? = null) : QuickItem

    fun loggedAt(day: LocalDate, now: ZonedDateTime): ZonedDateTime =
        EntryTime.resolve(day, time, (this as? Food)?.meal ?: MealType.UNKNOWN, now.toInstant(), now.zone)
}
internal data class QuickRead(val items: List<QuickItem>, val complete: Boolean)
internal object QuickEntry {
    private val justNow = Regex("\\bjust (?:had|ate|drank)\\b")

    /** NC-07: "just had" is now, so it goes to today whichever chat is open. */
    fun saysJustNow(text: String): Boolean = justNow.containsMatchIn(QuickEntryVocabulary.normalize(text))

    private val v = QuickEntryVocabulary
    private val energy = Regex("^(${v.numberPattern})\\s*(\\p{L}+)$")
    private val nutrient = Regex("^(${v.numberPattern})\\s*(\\p{L}+)\\s+(.+)$")

    /** Partial matches are help hints only, never persisted proposals. */
    fun read(text: String, library: List<FoodReference>, glassMl: Double, bottleMl: Double?): QuickRead {
        val normalized = v.normalize(text)
        if (normalized.isBlank() || normalized.length > 4000) return QuickRead(emptyList(), false)
        var meal = MealType.UNKNOWN
        var pending: QuickItem.Food? = null
        val items = mutableListOf<QuickItem>()
        var complete = true
        fun flush() { pending?.let(items::add); pending = null }
        for (raw in normalized.split(v.split)) {
            var part = raw.trim()
            while (true) {
                val prefix = v.fillers.firstOrNull { part.startsWith("$it ") } ?: break
                part = part.removePrefix("$prefix ")
            }
            val prefix = v.meals.keys.firstOrNull { part.startsWith("$it ") }
            val suffix = v.meals.keys.firstOrNull { part.endsWith(" ${v.mealSuffix}$it") }
            if (prefix != null && suffix != null && v.meals[prefix] != v.meals[suffix]) {
                flush(); complete = false; continue
            }
            if (prefix != null || suffix != null) {
                flush()
                meal = v.meals.getValue(prefix ?: requireNotNull(suffix))
                if (prefix != null) part = part.removePrefix("$prefix ")
                if (suffix != null) part = part.removeSuffix(" ${v.mealSuffix}$suffix")
            }
            val startTime = v.timePrefix.matchEntire(part)
            val endTime = v.timeSuffix.matchEntire(part)
            val time = when {
                startTime != null -> v.clockTime(startTime.groupValues[1], startTime.groupValues[2], startTime.groupValues[3])
                endTime != null -> v.clockTime(endTime.groupValues[2], endTime.groupValues[3], endTime.groupValues[4])
                else -> null
            }
            if (startTime != null || endTime != null) {
                flush()
                if (time == null || startTime != null && endTime != null) {
                    complete = false
                    continue
                }
                part = startTime?.groupValues?.get(4) ?: requireNotNull(endTime).groupValues[1]
            }
            val extra = nutrient.matchEntire(part)
            if (pending != null && extra != null) {
                val (n, u, label) = extra.destructured
                val key = v.nutrientNames[label] ?: NutrientCatalog.all.firstOrNull {
                    folded(it.key) == folded(label) || folded(it.label) == folded(label)
                }?.key
                val definition = key?.let { NutrientCatalog[it] }
                val value = v.number(n) ?: n.toDoubleOrNull()?.takeIf { it == 0.0 }
                if (definition != null && key != "kcal" && v.unit(u) == definition.unit.symbol &&
                    value != null && value in 0.0..definition.max && key !in pending!!.values) {
                    pending = pending!!.copy(values = pending!!.values + (key!! to value))
                    continue
                }
            }
            flush()
            val calories = energy.matchEntire(part)
            if (calories != null && v.unit(calories.groupValues[2]) == "kcal") {
                val value = v.number(calories.groupValues[1]) ?: calories.groupValues[1].toDoubleOrNull()?.takeIf { it == 0.0 }
                if (value != null && value in 0.0..NutrientCatalog["kcal"]!!.max) {
                    pending = QuickItem.Food(if (meal == MealType.UNKNOWN) "Stated calories" else meal.label,
                        1.0, "meal", meal, mapOf("kcal" to value), time = time)
                    continue
                }
            }
            val item = water(part, glassMl, bottleMl)?.copy(time = time) ?: saved(part, meal, library)?.copy(time = time)
            if (item != null) items.add(item) else complete = false
        }
        flush()
        return QuickRead(items, complete && items.isNotEmpty())
    }
    private fun water(part: String, glassMl: Double, bottleMl: Double?): QuickItem.Water? {
        if (part == v.myBottle) return bottleMl?.takeIf(::validDrinkMl)?.let { QuickItem.Water(it) }
        val match = v.amount.matchEntire(part) ?: return null
        val amount = v.number(match.groupValues[1]) ?: return null
        val rawWords = match.groupValues[2].trim().removePrefix(v.article).split(' ')
        val words = if (rawWords.size == 3 && rawWords[1] == v.volumeConnector) listOf(rawWords[0], rawWords[2]) else rawWords
        if (words.size !in 1..2) return null
        val unit = v.unit(words[0])
        if (words.size == 2 && words[1] !in v.water) return null
        if (words.size == 1 && unit != "bottle") return null
        val ml = when (unit) {
            "ml" -> amount
            "l" -> amount * 1000
            "glass" -> amount * glassMl
            "bottle" -> bottleMl?.times(amount)
            else -> null
        }
        return ml?.takeIf(::validDrinkMl)?.let { QuickItem.Water(it) }
    }
    private fun saved(part: String, meal: MealType, library: List<FoodReference>): QuickItem.Food? {
        val match = v.amount.matchEntire(part) ?: return null
        val amount = v.number(match.groupValues[1]) ?: return null
        val rest = match.groupValues[2].trim().removePrefix(v.article)
        fun matches(name: String) = library.filter { ref ->
            (listOfNotNull(ref.food.name, ref.food.label) + ref.food.aliases).any { folded(it) == folded(name) }
        }.distinctBy(FoodReference::id)
        val direct = matches(rest)
        val unit: String
        val ref: FoodReference
        if (direct.isNotEmpty()) {
            ref = direct.singleOrNull() ?: return null
            unit = ref.food.unit ?: return null
            if (v.unit(folded(unit)) in v.nonCountUnits) return null
        } else {
            val words = rest.split(' ', limit = 2)
            if (words.size != 2) return null
            ref = matches(words[1]).singleOrNull() ?: return null
            unit = v.unit(words[0])
            if (unit in setOf("serving", "portion") && folded(ref.food.unit.orEmpty()).removeSuffix("s") != unit) return null
        }
        val values = validatedSavedFoodScale(ref.food, amount, unit) ?: return null
        return QuickItem.Food(requireNotNull(ref.food.name), amount, unit, meal, values, ref)
    }
    fun examples(library: List<FoodReference>, glassMl: Double, bottleMl: Double?,
        history: List<StarterHistory> = emptyList(), now: java.time.ZonedDateTime = java.time.ZonedDateTime.now(),
        hasKey: Boolean = false): List<String> =
        ChatStarters.build(library, glassMl, bottleMl, history, now, hasKey)
    fun help(read: QuickRead, examples: List<String>): String = buildString {
        append("Without an AI key, Ahaarly understands simple entries only. Nothing was logged.")
        if (read.items.isNotEmpty()) append("\nI understood: " + read.items.joinToString { it.name } + ".")
        append("\nTry:\n" + examples.joinToString("\n") { "• $it" })
        append("\nPhotos, descriptions, corrections and questions need AI.")
    }
}
