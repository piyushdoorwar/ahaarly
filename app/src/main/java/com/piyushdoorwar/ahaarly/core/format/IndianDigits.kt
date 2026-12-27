package com.piyushdoorwar.ahaarly.core.format

/** CL-23, UC-31: digits typed in an Indian script read as 0 to 9; every other character stays. */
internal object IndianDigits {
    /** Zero of Devanagari, Bengali, Gurmukhi, Gujarati, Odia, Tamil, Telugu, Kannada, Malayalam and Urdu. */
    private val zeros = charArrayOf('\u0966', '\u09E6', '\u0A66', '\u0AE6', '\u0B66', '\u0BE6', '\u0C66', '\u0CE6', '\u0D66', '\u06F0')

    fun toLatin(text: String): String {
        if (text.all { it < '\u06F0' }) return text
        return buildString(text.length) {
            text.forEach { c ->
                val zero = zeros.firstOrNull { c in it..(it + 9) }
                append(if (zero == null) c else '0' + (c - zero))
            }
        }
    }
}
