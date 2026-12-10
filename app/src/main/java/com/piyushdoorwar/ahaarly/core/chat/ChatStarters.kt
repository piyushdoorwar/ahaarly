package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Minimal local Room projection; no nutrition, photos, notes or network payload. */
data class StarterHistory(val foodDay: String, val eatenAt: Long, val offsetSeconds: Int,
    val savedFoodId: String?, val amount: Double, val unit: String)

internal object ChatStarters {
    private fun band(hour: Int) = when (hour) {
        in 4..10 -> 0
        in 11..14 -> 1
        in 15..17 -> 2
        else -> 3
    }

    private fun hour(row: StarterHistory): Int? = runCatching {
        Instant.ofEpochMilli(row.eatenAt).atOffset(ZoneOffset.ofTotalSeconds(row.offsetSeconds)).hour
    }.getOrNull()

    private fun amountText(value: Double): String? = value.takeIf { it.isFinite() && it > 0 }
        ?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }

    /** Verify the exact saved identity and amount against the same parser used by Send. */
    private fun candidate(ref: FoodReference, row: StarterHistory, library: List<FoodReference>,
        glassMl: Double, bottleMl: Double?): String? {
        val amount = amountText(row.amount) ?: return null
        val name = ref.food.name ?: return null
        if (row.unit.isBlank()) return null
        val wanted = ref.food.scale(row.amount, row.unit) ?: return null
        for (alias in listOf(name) + ref.food.aliases) {
            for (text in listOf("$amount $alias", "$amount ${row.unit} $alias")) {
                val parsed = QuickEntry.read(text, library, glassMl, bottleMl)
                val food = parsed.items.singleOrNull() as? QuickItem.Food ?: continue
                if (parsed.complete && food.saved?.id == ref.id && food.amount == row.amount &&
                    food.values == wanted &&
                    ref.food.portionRatio(food.amount, food.unit) == ref.food.portionRatio(row.amount, row.unit)) return text
            }
        }
        return null
    }

    fun build(library: List<FoodReference>, glassMl: Double, bottleMl: Double?, history: List<StarterHistory>,
        now: ZonedDateTime, hasKey: Boolean): List<String> {
        val today = DayBoundary.dayOf(now.toInstant(), now.zone)
        val rows = history.filter {
            val date = runCatching { LocalDate.parse(it.foodDay) }.getOrNull()
            date != null && date in today.minusDays(29)..today && it.eatenAt <= now.toInstant().toEpochMilli()
        }
        val usable = library.filter { it.food.issues().isEmpty() }
        if (rows.isEmpty()) {
            // EC-01 fixed examples for a new user; no-key filter is still authoritative.
            return listOf("250 ml water", "2 roti and dal for lunch", "Lunch 600 kcal")
                .filter { hasKey || QuickEntry.read(it, usable, glassMl, bottleMl).complete }
        }
        val inBand = rows.filter { hour(it)?.let(::band) == band(now.hour) && it.savedFoodId != null }
        val byId = usable.associateBy(FoodReference::id)
        val ranked = inBand.groupBy { it.savedFoodId }.entries.sortedWith(
            compareByDescending<Map.Entry<String?, List<StarterHistory>>> { it.value.size }
                .thenByDescending { it.value.maxOf(StarterHistory::eatenAt) }
                .thenBy { it.key.orEmpty() })
        val usual = ranked.firstNotNullOfOrNull { (id, entries) ->
            val ref = byId[id] ?: return@firstNotNullOfOrNull null
            val portions = entries.groupBy { it.amount to folded(it.unit) }.values.sortedWith(
                compareByDescending<List<StarterHistory>> { it.size }
                    .thenByDescending { it.maxOf(StarterHistory::eatenAt) })
            portions.firstNotNullOfOrNull { group ->
                candidate(ref, group.maxBy(StarterHistory::eatenAt), usable, glassMl, bottleMl)
            }
        }
        val water = amountText(glassMl)?.let { "$it ml water" }
        return buildList {
            usual?.let(::add)
            water?.takeIf { QuickEntry.read(it, usable, glassMl, bottleMl).complete }?.let(::add)
            if (hasKey && rows.any { it.foodDay == today.minusDays(1).toString() })
                add("What did I eat yesterday?")
        }.distinct().take(3)
    }
}
