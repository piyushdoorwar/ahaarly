package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** FL-20: the entries of one meal in another meal or on another food day, before the review. */
internal object MealMove {
    const val LATER = "Some of these times are still to come on that day. Choose an earlier day."

    /** Another meal keeps the times as they are; another day keeps each clock time on that food day (DC-03). */
    fun move(entries: List<FoodEntry>, meal: MealType, day: LocalDate, zone: ZoneId): List<FoodEntry> = entries.map { entry ->
        val moved = entry.copy(meal_type = meal.key)
        if (entry.date == day.toString()) return@map moved
        val local = Instant.ofEpochMilli(entry.eaten_at).atOffset(ZoneOffset.ofTotalSeconds(entry.eaten_at_offset))
        val at = EntryTime.resolve(day, local.toLocalTime(), meal, Instant.EPOCH, zone)
        moved.copy(date = day.toString(), eaten_at = at.toInstant().toEpochMilli(), eaten_at_offset = at.offset.totalSeconds)
    }

    /** Why the move cannot be reviewed yet, or null. */
    fun issue(entries: List<FoodEntry>, moved: List<FoodEntry>, now: Instant): String? = when {
        moved == entries -> "Choose another meal or day."
        moved.zip(entries).any { (to, from) -> to.date != from.date && to.eaten_at > now.toEpochMilli() } -> LATER
        else -> null
    }

    /** "Dal, Rice, Curd, Roti, Raita and 3 more" */
    fun names(entries: List<FoodEntry>, most: Int = 5): String {
        val more = entries.size - most
        return entries.take(most).joinToString(", ") { it.name } + if (more > 0) " and $more more" else ""
    }

    fun removedText(entries: List<FoodEntry>, meal: MealType): String =
        "Removed ${entries.size} ${if (entries.size == 1) "item" else "items"} from ${meal.label}"
}
