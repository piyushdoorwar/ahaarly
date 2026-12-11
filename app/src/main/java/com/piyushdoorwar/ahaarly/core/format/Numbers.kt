package com.piyushdoorwar.ahaarly.core.format

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.text.NumberFormat

/**
 * ND-01..ND-04: the one place that turns a stored number into display text.
 * Stored values keep full precision; totals are summed before they reach here (ND-03).
 */
object Numbers {
    /** ND-02: decimal places shown for a unit. */
    fun decimalsFor(unit: String?): Int = when (unit?.trim()?.lowercase(Locale.ROOT)) {
        "kcal", "steps", "ml", "millilitre", "millilitres", "milliliter", "milliliters" -> 0
        "g", "mg", "mcg", "µg" -> 1
        else -> 2
    }

    /** A number rounded for [unit], with a trailing `.0` dropped and `<0.1` for tiny positives. */
    fun text(value: Double, unit: String?, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String {
        if (!value.isFinite()) return "—"
        val decimals = decimalsFor(unit)
        val rounded = round(value, decimals)
        val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = decimals }
        return if (value > 0 && rounded.signum() == 0) "<" + number.format(BigDecimal.ONE.movePointLeft(decimals))
        else number.format(rounded)
    }

    /**
     * The same rounding as [text] for text Claude reads (lookups, cached food lines, validator messages):
     * no grouping and a `.` decimal point whatever the phone's locale, so `1250.5` never becomes `1.250,5`.
     */
    fun forClaude(value: Double, unit: String?): String {
        if (!value.isFinite()) return "—"
        val decimals = decimalsFor(unit)
        val rounded = round(value, decimals)
        return if (value > 0 && rounded.signum() == 0) "<" + BigDecimal.ONE.movePointLeft(decimals).toPlainString()
        else plain(rounded)
    }

    /** [text] followed by the unit, such as `65.4 g` or `1123 kcal`. */
    fun withUnit(value: Double, unit: String): String = "${text(value, unit)} $unit"

    /** ND-04: an editable field's starting text. Same rounding, never a `<` marker. */
    fun editable(value: Double, unit: String?): String =
        if (value.isFinite()) plain(round(value, decimalsFor(unit))) else ""

    /** ND-04: accept at most one decimal for edited g/mg/mcg values, with either decimal mark.
     * Other units retain their existing validation rules. Reject scientific notation for these units.
     */
    fun validNutrientInput(raw: String, unit: String?): Boolean {
        if (decimalsFor(unit) != 1 || raw.isBlank()) return true
        return raw.trim().matches(Regex("[+]?(?:[0-9]+(?:[.,][0-9]?)?|[.,][0-9])"))
    }

    private fun round(value: Double, decimals: Int): BigDecimal =
        BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP)

    private fun plain(value: BigDecimal): String {
        val stripped = value.stripTrailingZeros()
        return if (stripped.signum() == 0) "0" else stripped.toPlainString()
    }
}
