package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryHit
import com.piyushdoorwar.ahaarly.core.lookup.CatalogChat
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFoodMatcher
import com.piyushdoorwar.ahaarly.core.model.claudeAmount
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/** LT-01, LT-02, HX-02: runs Claude's read-only lookups on the device and returns plain text. */
internal class ChatLookups(
    private val dao: DayDao, private val drinks: DrinkDao, private val health: HealthConnectGateway,
    /** LT-08: the catalog's first page for a query; null when it cannot be reached. */
    private val catalogSearch: suspend (String) -> List<CatalogDiscoveryHit>? = { null },
) {

    suspend fun run(
        name: String, input: JsonObject, library: List<FoodReference>, settings: Settings, today: LocalDate, zone: ZoneId, onFailure: () -> Unit = {},
    ): String = Lookups.trim(when (name) {
        Lookups.SEARCH_MY_FOODS -> searchFoods(library, Lookups.text(input, "query"))
        Lookups.SEARCH_CATALOG -> searchCatalog(Lookups.text(input, "query"), onFailure)
        Lookups.FOOD_LOG -> foodLog(input, today)
        Lookups.HEALTH_DATA -> healthData(input, settings, today, zone, onFailure)
        else -> "Unknown lookup."
    })

    fun status(name: String): String = when (name) {
        Lookups.SEARCH_MY_FOODS -> "Checking your saved foods…"
        Lookups.SEARCH_CATALOG -> "Checking the Ahaarly catalog…"
        Lookups.FOOD_LOG -> "Reading your food log…"
        Lookups.WEEK_DIGEST -> "Reading your weekly nutrition…"
        else -> "Reading your activity…"
    }

    /** LT-08, LT-20: a failure is silent to me and reaches Claude as "catalog unavailable". */
    private suspend fun searchCatalog(raw: String?, onFailure: () -> Unit): String {
        val query = CatalogChat.query(raw) ?: return "Give a product name or brand of at least 3 letters and at most 80 characters."
        val hits = try {
            catalogSearch(query)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (hits == null) {
            onFailure()
            return CatalogChat.UNAVAILABLE
        }
        return CatalogChat.result(hits, query)
    }

    private fun searchFoods(library: List<FoodReference>, query: String?): String {
        if (query.isNullOrBlank()) return "Provide a saved-food name, brand, alias, or size to search for."
        val found = MyFoodMatcher.search(library, query)
        if (found.isEmpty()) return "No saved food matches \"$query\"."
        return found.joinToString("\n") { ref ->
            val n = ref.food.nutrients
            fun v(key: String) = n[key]?.let(::claudeAmount) ?: "?"
            MyFoodMatcher.contextLine(ref) + " | ${v("kcal")} kcal P${v("protein_g")} C${v("carbs_g")} F${v("fat_g")}"
        }
    }

    private suspend fun foodLog(input: JsonObject, today: LocalDate): String {
        val from = Lookups.text(input, "from")
        val to = Lookups.text(input, "to")
        if (from == null || to == null) return "Give both from and to as dates no later than $today."
        val range = Lookups.range(from, to, today, Lookups.FOOD_LOG_DAYS)
            ?: return "Give from and to as dates no later than $today."
        return Lookups.foodLog(generateSequence(range.start) { it.plusDays(1) }.takeWhile { it <= range.endInclusive }.toList().map { day ->
            val rows = dao.entries(day.toString()).filter(FoodEntry::isLogged)
            val foods = if (rows.isEmpty()) null
            else rows.joinToString("\n") { row ->
                "- ${row.meal_type}: ${row.foodItem().recordName} ${claudeAmount(row.quantity, row.unit)} ${row.unit} | " +
                    "${row.foodItem().allValues().entries.joinToString { (key, value) -> "$key=$value" }} | " +
                    "${Instant.ofEpochMilli(row.eaten_at).atOffset(ZoneOffset.ofTotalSeconds(row.eaten_at_offset)).toLocalTime()} [entry ${row.id}]"
            } + "\n  total ${claudeAmount(rows.sumOf { it.kcal }, "kcal")} kcal P${claudeAmount(rows.sumOf { it.protein_g }, "g")} " +
                "C${claudeAmount(rows.sumOf { it.carbs_g }, "g")} F${claudeAmount(rows.sumOf { it.fat_g }, "g")}"
            // SK-67: the drink log holds Ahaarly's own drinks only; those of other apps are never here (HC-14).
            Lookups.LogDay(day.toString(), foods, drinks.loggedOn(day.toString()).sortedBy(DrinkEntry::consumedAt).map { drink ->
                Lookups.LogDrink(drink.id, drink.label, drink.volumeMl,
                    Instant.ofEpochMilli(drink.consumedAt).atOffset(ZoneOffset.ofTotalSeconds(drink.offsetSeconds)).toLocalTime(), drink.foodEntryId)
            })
        })
    }

    private suspend fun healthData(
        input: JsonObject, settings: Settings, today: LocalDate, zone: ZoneId, onFailure: () -> Unit,
    ): String {
        val from = Lookups.text(input, "from")
        val to = Lookups.text(input, "to")
        if (from == null || to == null) return "Give both from and to as dates no later than $today."
        val range = Lookups.range(from, to, today, Lookups.HEALTH_DAYS)
            ?: return "Give from and to as dates no later than $today."
        val kindKeys = Lookups.strings(input, "kinds")
            ?: return "Choose one or more valid kinds: weight, height, steps, active_calories."
        if (kindKeys.isEmpty() || kindKeys.any { HealthKind.of(it) == null }) {
            return "Choose one or more valid kinds: weight, height, steps, active_calories."
        }
        val kinds = kindKeys.mapNotNull(HealthKind::of).distinct()
        val granted = try {
            health.grantedPermissions()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onFailure()
            emptySet()
        }
        val limit = Lookups.legacyHistoryLimit(granted, today)
        val readableStart = limit?.let(range.start::coerceAtLeast) ?: range.start
        val olderDataNote = if (range.start < today.minusDays(30))
            "Older data may be missing.\n\n" else ""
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
                    onFailure()
                    "$label: could not be read"
                }
            }
        }.joinToString("\n\n")
    }
}
