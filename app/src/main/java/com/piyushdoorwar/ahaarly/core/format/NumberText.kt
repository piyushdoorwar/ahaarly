package com.piyushdoorwar.ahaarly.core.format

/**
 * UC-31: the one reader for a typed amount. A decimal point or a decimal comma, and the digits of
 * Indian scripts; no sign, letters, exponent, group separators or second separator.
 */
internal object NumberText {
    private val shape = Regex("[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+")

    fun read(text: String): Double? {
        val typed = IndianDigits.toLatin(text.trim())
        if (!shape.matches(typed)) return null
        return typed.replace(',', '.').toDoubleOrNull()?.takeIf(Double::isFinite)
    }
}
