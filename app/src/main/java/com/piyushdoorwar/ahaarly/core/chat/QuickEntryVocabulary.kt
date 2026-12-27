package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.format.IndianDigits
import com.piyushdoorwar.ahaarly.core.model.MealType
import java.time.LocalTime
import java.util.Locale

/** QE-02: accepted spellings live here, not in UI or persistence. */
internal object QuickEntryVocabulary {
    val numbers = mapOf("one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0,
        "half" to 0.5, "quarter" to 0.25, "dedh" to 1.5, "dhai" to 2.5, "½" to 0.5, "¼" to 0.25)
    val units = mapOf(
        "ml" to "ml", "millilitre" to "ml", "millilitres" to "ml", "milliliter" to "ml", "milliliters" to "ml",
        "l" to "l", "litre" to "l", "litres" to "l", "liter" to "l", "liters" to "l",
        "glass" to "glass", "glasses" to "glass", "cup" to "cup", "cups" to "cup",
        "bottle" to "bottle", "bottles" to "bottle", "kcal" to "kcal", "cal" to "kcal", "calories" to "kcal",
        "g" to "g", "gram" to "g", "grams" to "g", "mg" to "mg", "mcg" to "mcg", "kg" to "kg")
    val meals = mapOf("breakfast" to MealType.BREAKFAST, "nashta" to MealType.BREAKFAST,
        "lunch" to MealType.LUNCH, "khana" to MealType.LUNCH, "dinner" to MealType.DINNER, "snack" to MealType.SNACK)
    val water = setOf("water", "pani", "paani")
    // QE-02a: leading command verbs are ignored; the remainder must still read fully (QE-03).
    val fillers = listOf("i had", "i drank", "i ate", "just", "drank", "ate",
        "add", "log", "had", "drink", "please add", "please log", "i have had", "i just had", "i just drank", "i just ate")
    val nutrientNames = mapOf("protein" to "protein_g", "carbs" to "carbs_g", "carbohydrates" to "carbs_g",
        "fat" to "fat_g", "fiber" to "fiber_g", "fibre" to "fiber_g")
    val numberPattern = "(?:[0-9]+/[0-9]+|[0-9]+(?:\\.[0-9]+)?|${numbers.keys.joinToString("|") { Regex.escape(it) }})"
    val amount = Regex("^($numberPattern)\\s*(.+)$")
    val split = Regex("\\s*(?:,|\\n|\\band\\b)\\s*")
    private const val clock = "(\\d{1,2})(?::(\\d{2}))?\\s*([ap]m)?"
    val timePrefix = Regex("^at $clock (.+)$")
    val timeSuffix = Regex("^(.+) at $clock$")
    val myBottle = "my bottle"
    val article = "a "
    const val volumeConnector = "of"
    val mealSuffix = "for "
    val nonCountUnits = setOf("g", "kg", "mg", "ml", "l", "kcal")
    fun normalize(text: String) = IndianDigits.toLatin(text).lowercase(Locale.ROOT).trim().replace(Regex("[\\t ]+"), " ")
    fun unit(word: String) = units[word] ?: word
    fun clockTime(hour: String, minute: String, period: String): LocalTime? {
        val hours = hour.toInt()
        val minutes = minute.toIntOrNull() ?: 0
        if (minutes !in 0..59) return null
        return when {
            period.isEmpty() && minute.isNotEmpty() && hours in 0..23 -> LocalTime.of(hours, minutes)
            period.isNotEmpty() && hours in 1..12 -> LocalTime.of(hours % 12 + if (period == "pm") 12 else 0, minutes)
            else -> null
        }
    }
    fun number(word: String): Double? {
        val value = numbers[word] ?: if ('/' in word) {
            val parts = word.split('/')
            val numerator = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
            val denominator = parts.getOrNull(1)?.toDoubleOrNull() ?: return null
            if (parts.size != 2 || denominator <= 0) return null
            numerator / denominator
        } else word.toDoubleOrNull()
        return value?.takeIf { it.isFinite() && it > 0 }
    }
}
