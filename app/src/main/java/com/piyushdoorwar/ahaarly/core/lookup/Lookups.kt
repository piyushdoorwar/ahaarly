package com.piyushdoorwar.ahaarly.core.lookup

import com.piyushdoorwar.ahaarly.core.model.claudeAmount
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Spec 15: read-only lookups the app runs for Claude within one turn. */
object Lookups {
    const val SEARCH_MY_FOODS = "search_my_foods"
    const val SEARCH_CATALOG = "search_catalog"
    const val FOOD_LOG = "get_food_log"
    const val HEALTH_DATA = "get_health_data"
    const val WEEK_DIGEST = "get_week_digest"
    val names = setOf(SEARCH_MY_FOODS, SEARCH_CATALOG, FOOD_LOG, HEALTH_DATA, WEEK_DIGEST)

    const val MAX_PER_MESSAGE = 4
    const val RESULT_LIMIT = 4000
    const val FOOD_LOG_DAYS = 14L
    const val HEALTH_DAYS = 30L

    /** HX-07: respect the normal history window even on an upgrade with a legacy history grant. */
    fun legacyHistoryLimit(granted: Set<String>, today: LocalDate): LocalDate? =
        if ("android.permission.health.READ_HEALTH_DATA_HISTORY" in granted) today.minusDays(30) else null

    val limitReached = "Lookup limit reached for this message. Answer now with what you have."

    fun text(input: JsonObject, key: String): String? =
        (input[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun strings(input: JsonObject, key: String): List<String>? {
        val values = input[key] as? JsonArray ?: return null
        return buildList {
            for (value in values) {
                add((value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null)
            }
        }
    }

    /** HX-03: send Health Connect results only in the turn that requested them. */
    fun redactHealthResultsForReplay(turns: List<JsonArray>): List<JsonArray> {
        val healthCalls = turns.asSequence().flatten().filterIsInstance<JsonObject>()
            .filter { text(it, "type") == "tool_use" && text(it, "name") in setOf(HEALTH_DATA, WEEK_DIGEST) }
            .mapNotNull { text(it, "id") }.toSet()
        if (healthCalls.isEmpty()) return turns
        return turns.map { blocks ->
            JsonArray(blocks.map { block ->
                if (block is JsonObject && text(block, "type") == "tool_result" &&
                    text(block, "tool_use_id") in healthCalls
                ) JsonObject(block + ("content" to JsonPrimitive("Health data is available only for the turn that requested it.")))
                else block
            })
        }
    }

    /** LT-01: a valid range ending no later than today and spanning at most [maxDays]; null if unusable. */
    fun range(from: String?, to: String?, today: LocalDate, maxDays: Long): ClosedRange<LocalDate>? {
        val start = parse(from) ?: return null
        val end = (parse(to) ?: start).coerceAtMost(today)
        if (start > end) return null
        return start.coerceAtLeast(end.minusDays(maxDays - 1))..end
    }

    /** SK-67: a food day as Claude reads it; [foods] is null when nothing was eaten. */
    internal data class LogDay(val date: String, val foods: String?, val drinks: List<LogDrink>)
    internal data class LogDrink(val id: String, val name: String, val volumeMl: Double, val time: LocalTime, val foodId: String?)

    /** SK-67, LT-03: food rows come first in the limit; when it is reached, drinks fall back to their total. */
    internal fun foodLog(days: List<LogDay>): String {
        fun write(rows: Boolean) = days.joinToString("\n") { day ->
            val lines = buildList {
                day.foods?.let(::add)
                if (rows) day.drinks.forEach {
                    add("- drink: ${it.name} ${claudeAmount(it.volumeMl, "ml")} ml | ${it.time} [drink ${it.id}]" +
                        it.foodId?.let { food -> " of [entry $food]" }.orEmpty())
                }
                if (day.drinks.isNotEmpty()) add("  fluids_ml ${claudeAmount(day.drinks.sumOf(LogDrink::volumeMl), "ml")}")
            }
            if (lines.isEmpty()) "${day.date}: nothing logged"
            else day.date + (if (day.foods == null) ": no food logged\n" else ":\n") + lines.joinToString("\n")
        }
        return write(rows = true).takeIf { it.length <= RESULT_LIMIT } ?: write(rows = false)
    }

    /** LT-03: results are trimmed so a lookup cannot crowd the context. */
    fun trim(result: String): String =
        if (result.length <= RESULT_LIMIT) result else result.take(RESULT_LIMIT - 20) + "\n[result trimmed]"

    private fun parse(value: String?): LocalDate? = try {
        value?.let(LocalDate::parse)
    } catch (_: DateTimeParseException) {
        null
    }
}

/** HX-01: the body and activity kinds Claude may read, each off until I turn it on. */
enum class HealthKind(val key: String, val label: String) {
    WEIGHT("weight", "Weight"),
    HEIGHT("height", "Height"),
    STEPS("steps", "Steps"),
    ACTIVE_CALORIES("active_calories", "Active calories burned");

    companion object {
        fun of(key: String): HealthKind? = entries.firstOrNull { it.key == key }
    }
}
