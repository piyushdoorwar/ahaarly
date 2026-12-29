package com.piyushdoorwar.ahaarly.core.export

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** BK-29: the food log as one spreadsheet file, for the person or their dietitian to read. */
object FoodLogCsv {
    enum class Range(val label: String) { LAST_30_DAYS("Last 30 days"), THIS_YEAR("This year"), EVERYTHING("Everything") }

    data class Line(
        val day: String, val at: Long, val offsetSeconds: Int, val meal: String, val drink: Boolean, val name: String, val brand: String? = null,
        val amount: Double? = null, val unit: String? = null, val volumeMl: Double? = null,
        val nutrients: Map<String, Double> = emptyMap(), val source: String = "", val note: String? = null,
    )

    /** The food days of [range]; [days] are those of everything logged, for Everything. */
    fun days(range: Range, today: LocalDate, days: List<LocalDate>): ClosedRange<LocalDate> = when (range) {
        Range.LAST_30_DAYS -> today.minusDays(29)..today
        Range.THIS_YEAR -> LocalDate.of(today.year, 1, 1)..today
        Range.EVERYTHING -> (days.minOrNull() ?: today)..(days.maxOrNull() ?: today)
    }

    fun fileName(days: ClosedRange<LocalDate>) = "ahaarly-food-log-${days.start}-to-${days.endInclusive}.csv"

    val headings: List<String> get() = listOf("Food day", "Time", "Meal", "Kind", "Name", "Brand", "Amount", "Unit", "Volume (mL)") +
        NutrientCatalog.all.map { "${it.label} (${it.unit.symbol})" } + listOf("Source", "Note")

    fun write(lines: List<Line>): String = buildString {
        // The mark makes Excel read the names in any script as UTF-8.
        append('\uFEFF')
        row(headings)
        for (line in lines.sortedWith(compareBy({ it.day }, { it.at }))) row(
            listOf(line.day, clock.format(Instant.ofEpochMilli(line.at).atOffset(ZoneOffset.ofTotalSeconds(line.offsetSeconds))), text(line.meal),
                if (line.drink) "drink" else "food", text(line.name), text(line.brand), number(line.amount), text(line.unit), number(line.volumeMl)) +
                NutrientCatalog.all.map { number(line.nutrients[it.key]) } + listOf(text(line.source), text(line.note)))
    }

    private val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    private fun StringBuilder.row(cells: List<String>) {
        cells.joinTo(this, ",") { cell -> if (cell.any { it in ",\"\r\n" }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell }
        append("\r\n")
    }

    /** Unknown is an empty cell, never 0; a point for decimals and no rounding. */
    private fun number(value: Double?): String = if (value == null || !value.isFinite()) "" else BigDecimal(value.toString()).stripTrailingZeros().toPlainString()

    /** A name can never run as a formula. */
    private fun text(value: String?): String = value.orEmpty().let { if (it.firstOrNull() in FORMULA) "'$it" else it }
    private val FORMULA = setOf('=', '+', '-', '@', '\t', '\r')
}
