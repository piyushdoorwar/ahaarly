package com.piyushdoorwar.ahaarly.core.format

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** LK-88 / LK-92: text that TalkBack reads and dates and times shown the way the phone does. */
object Spoken {
    /** A nutrient with no value: shown as a dash and read as "<name> not logged". */
    const val MISSING_VALUE = "\u2014"

    fun notLogged(name: String): String = "$name not logged"

    /**
     * LK-88: the words for a row that shows short macro labels ("P 12 g C 30 g F 9 g Fi 4 g").
     * A null value is read as not logged; fibre is left out when the row does not show it.
     */
    fun macros(protein: Double?, carbs: Double?, fat: Double?, fiber: Double? = null, showFiber: Boolean = fiber != null): String =
        buildList {
            add(part("Protein", protein))
            add(part("carbohydrate", carbs))
            add(part("fat", fat))
            if (showFiber) add(part("fibre", fiber))
        }.joinToString(", ")

    /** DX-20: the same four nutrients shown in words, leaving out what is zero or unknown. */
    fun shownMacros(protein: Double?, carbs: Double?, fat: Double?, fiber: Double?, more: Int = 0): String =
        listOfNotNull(shown(protein, "protein"), shown(carbs, "carbs"), shown(fat, "fat"), shown(fiber, "fiber"),
            "+$more more".takeIf { more > 0 }).joinToString(" \u00b7 ")

    private fun shown(grams: Double?, name: String): String? {
        val value = Numbers.text(grams?.takeIf { it.isFinite() && it > 0 } ?: return null, "g")
        return "$value g $name".takeIf { !value.startsWith("<") }
    }

    private fun part(name: String, grams: Double?): String =
        if (grams == null || !grams.isFinite()) notLogged(name)
        else "$name ${Numbers.text(grams, "g")} ${if (grams == 1.0) "gram" else "grams"}"

    /** LK-92: the Dashboard's day format, "Wed, 23 Dec". */
    val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())

    fun day(date: LocalDate): String = date.format(dayFormat)

    /** LK-99: a picked date field shows the year as well, "Wed, 23 Dec 2026". */
    fun fieldDay(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()))

    /** LK-92: a clock time in the phone's 12 or 24-hour setting. */
    fun clockPattern(is24Hour: Boolean): String = if (is24Hour) "HH:mm" else "h:mm a"

    fun clock(time: LocalTime, is24Hour: Boolean): String =
        time.format(DateTimeFormatter.ofPattern(clockPattern(is24Hour), Locale.getDefault()))
}
