package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFoodMatcher
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** LT-01, LT-02, HX-02: runs Claude's read-only lookups on the device and returns plain text. */
class ChatLookups(private val dao: DayDao, private val health: HealthConnectGateway) {

    suspend fun run(
        name: String, input: JsonObject, library: List<FoodReference>, settings: Settings, today: LocalDate, zone: ZoneId,
    ): String = Lookups.trim(when (name) {
        Lookups.SEARCH_MY_FOODS -> searchFoods(library, input.text("query").orEmpty())
        Lookups.FOOD_LOG -> foodLog(input, today)
        Lookups.HEALTH_DATA -> healthData(input, settings, today, zone)
        else -> "Unknown lookup."
    })

    fun status(name: String): String = when (name) {
        Lookups.SEARCH_MY_FOODS -> "Checking your saved foods…"
        Lookups.FOOD_LOG -> "Reading your food log…"
        else -> "Reading your activity…"
    }

    private fun searchFoods(library: List<FoodReference>, query: String): String {
        val found = MyFoodMatcher.search(library, query)
        if (found.isEmpty()) return "No saved food matches \"$query\"."
        return found.joinToString("\n") { ref ->
            val n = ref.food.nutrients
            fun v(key: String) = n[key]?.let(::displayAmount) ?: "?"
            MyFoodMatcher.contextLine(ref) + " | ${v("kcal")} kcal P${v("protein_g")} C${v("carbs_g")} F${v("fat_g")}"
        }
    }

    private suspend fun foodLog(input: JsonObject, today: LocalDate): String {
        val range = Lookups.range(input.text("from"), input.text("to"), today, Lookups.FOOD_LOG_DAYS)
            ?: return "Give from and to as dates no later than $today."
        return generateSequence(range.start) { it.plusDays(1) }.takeWhile { it <= range.endInclusive }.toList().map { day ->
            val rows = dao.entries(day.toString()).filter(FoodEntry::isLogged)
            if (rows.isEmpty()) "$day: nothing logged"
            else rows.joinToString("\n", prefix = "$day:\n") { row ->
                "- ${row.meal_type}: ${row.name} ${displayAmount(row.quantity, row.unit)} ${row.unit} | ${displayAmount(row.kcal, "kcal")} kcal " +
                    "P${displayAmount(row.protein_g, "g")} C${displayAmount(row.carbs_g, "g")} F${displayAmount(row.fat_g, "g")} [entry ${row.id}]"
            } + "\n  total ${displayAmount(rows.sumOf { it.kcal }, "kcal")} kcal P${displayAmount(rows.sumOf { it.protein_g }, "g")} " +
                "C${displayAmount(rows.sumOf { it.carbs_g }, "g")} F${displayAmount(rows.sumOf { it.fat_g }, "g")}"
        }.joinToString("\n")
    }

    private suspend fun healthData(input: JsonObject, settings: Settings, today: LocalDate, zone: ZoneId): String {
        val range = Lookups.range(input.text("from"), input.text("to"), today, Lookups.HEALTH_DAYS)
            ?: return "Give from and to as dates no later than $today."
        val kinds = input["kinds"]?.jsonArray.orEmpty().mapNotNull { HealthKind.of(it.jsonPrimitive.content) }.distinct()
        if (kinds.isEmpty()) return "Ask for at least one kind."
        val granted = try {
            health.grantedPermissions()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptySet()
        }
        val limit = health.historyLimit(settings.olderHistory, granted, today)
        val readableStart = limit?.let(range.start::coerceAtLeast) ?: range.start
        val olderDataNote = if ((!settings.olderHistory || health.historyPermission !in granted) &&
            range.start < today.minusDays(30)
        ) "Older data may be missing. Older history in Settings allows access when available.\n\n" else ""
        return olderDataNote + kinds.map { kind ->
            val label = kind.label.lowercase()
            when {
                kind !in settings.sharedKinds -> "$label: not shared by the user"
                health.permission(kind) !in granted -> "$label: Health Connect permission not granted"
                readableStart > range.endInclusive -> "$label: outside the allowed history"
                else -> try {
                    health.summary(kind, readableStart..range.endInclusive, zone)
                        .ifEmpty { listOf("no data") }.joinToString("\n", prefix = "$label:\n")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    "$label: could not be read"
                }
            }
        }.joinToString("\n\n")
    }

    private fun JsonObject.text(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
}
