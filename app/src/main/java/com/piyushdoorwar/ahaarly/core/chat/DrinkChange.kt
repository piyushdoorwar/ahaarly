package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.dashboard.MAX_DRINK_ML
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.format.Numbers
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

/** SK-68: what a drink becomes in the editor; a value nobody changed is null and keeps the drink's own. */
@Serializable
data class DrinkChange(
    val was: String, val volumeMl: Double? = null, val date: String? = null, val time: String? = null,
    /** SK-L: the time of a drink linked to a food follows the food, so the editor asks for the volume only. */
    val volumeOnly: Boolean = false,
)

/** SK-68: "250 mL, 14:00", with the day once the day itself changes. */
internal fun drinkWas(volumeMl: Double, date: LocalDate, time: LocalTime, dayChanges: Boolean): String =
    Numbers.withUnit(volumeMl, "mL") + ", " + time.format(DateTimeFormatter.ofPattern("HH:mm")) +
        if (dayChanges) ", " + date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)) else ""

/** SK-68: the volume rules are SK-13's; a linked drink takes a volume only. */
internal fun validateDrinkChange(
    volumeMl: Double?, foodDate: String?, time: String?, linked: Boolean, latestDay: LocalDate,
    currentMl: Double, currentDate: LocalDate, currentTime: LocalTime,
): SkillValidation<DrinkChange> {
    val issues = buildList {
        if (volumeMl == null && foodDate == null && time == null)
            add(SkillIssue("missing_change", "edit_drink.volume_ml", "give the new volume_ml, food_date or consumed_at_local, or ask the user"))
        if (volumeMl != null && !validDrinkMl(volumeMl))
            add(SkillIssue("invalid_volume", "edit_drink.volume_ml", "give the consumed mL, above 0 and at most ${MAX_DRINK_ML.toInt()}, or ask the user"))
        if (linked && (foodDate != null || time != null))
            add(SkillIssue("linked_drink", "edit_drink", "this drink's day and time follow its food; correct the food entry with replaces_entry_id instead"))
        val day = foodDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (foodDate != null && (day == null || day > latestDay))
            add(SkillIssue("invalid_date", "edit_drink.food_date", "give a date as YYYY-MM-DD no later than $latestDay"))
        if (time != null && runCatching { LocalTime.parse(time) }.isFailure)
            add(SkillIssue("invalid_time", "edit_drink.consumed_at_local", "give the local time as HH:mm"))
    }
    if (issues.isNotEmpty()) return SkillValidation.Invalid(issues)
    val day = foodDate?.takeIf { LocalDate.parse(it) != currentDate }
    return SkillValidation.Valid(DrinkChange(drinkWas(currentMl, currentDate, currentTime, day != null), volumeMl, day,
        time?.let { LocalTime.parse(it).format(DateTimeFormatter.ofPattern("HH:mm")) }, volumeOnly = linked))
}
