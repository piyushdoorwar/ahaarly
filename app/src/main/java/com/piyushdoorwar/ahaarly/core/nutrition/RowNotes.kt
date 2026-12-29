package com.piyushdoorwar.ahaarly.core.nutrition

import com.piyushdoorwar.ahaarly.core.chat.AlcoholWords
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.model.folded
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** CF-18: numbers that are possible but unlikely. It never blocks a save and never changes a value. */
object UnlikelyNumbers {
    const val MAX_ROW_KCAL = 2_500.0
    const val MAX_DRINK_ML = 3_000.0
    const val MISMATCH = "Calories don't match protein, carbs and fat. Check the values."

    fun food(name: String?, kcal: Double?, protein: Double?, carbs: Double?, fat: Double?): String? {
        if (kcal == null || !kcal.isFinite()) return null
        if (kcal > MAX_ROW_KCAL) return "${Numbers.text(kcal, "kcal")} kcal is a lot for one item. Check the amount."
        if (protein == null || carbs == null || fat == null || AlcoholWords.named(name)) return null
        val fromMacros = 4 * protein + 4 * carbs + 9 * fat
        val apart = abs(kcal - fromMacros)
        return MISMATCH.takeIf { apart > 100 && apart > 0.4 * maxOf(kcal, fromMacros) }
    }

    fun drink(volumeMl: Double?): String? = volumeMl?.takeIf { it.isFinite() && it > MAX_DRINK_ML }
        ?.let { "${Numbers.text(it, "mL")} mL is a lot for one drink. Check the amount." }
}

/** CF-17: a second log of the same thing is pointed out, not stopped. */
object RepeatLog {
    private const val WINDOW_MS = 2 * 60 * 60 * 1000L

    data class Entry(val name: String, val day: String, val at: Long, val offsetSeconds: Int, val quantity: Double, val unit: String)

    /** The nearest entry of the same food day with the same name and a time within two hours. */
    fun find(row: Entry, logged: List<Entry>): Entry? = logged
        .filter { it.day == row.day && abs(it.at - row.at) <= WINDOW_MS && folded(it.name).trim() == folded(row.name).trim() }
        .minByOrNull { abs(it.at - row.at) }

    fun line(entry: Entry, clock: DateTimeFormatter): String {
        val time = LocalTime.ofSecondOfDay(Math.floorMod(entry.at / 1000 + entry.offsetSeconds, 86_400L)).format(clock)
        return "You logged this at $time (${Numbers.text(entry.quantity, entry.unit)} ${entry.unit})."
    }
}
