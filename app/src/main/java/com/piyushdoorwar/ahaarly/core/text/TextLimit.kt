package com.piyushdoorwar.ahaarly.core.text

import java.text.BreakIterator

/** QR-07: how long each text field may be, and how typing or pasting meets that limit. */
object TextLimit {
    const val CHAT = 4_000
    const val PLANNER = 600
    const val FOOD_NAME = 120
    const val SHORT_NAME = 80
    const val UNIT = 30
    const val ALIASES = 10
    const val NOTES = 300
    const val AVOIDED = 40
    const val PORTION = 60
    const val COMMENT = 500
    const val MAX_FOOD_AMOUNT = 100_000.0

    data class Change(val text: String, /** Pasted text was cut to fit. */ val shortened: Boolean = false)

    /** Control characters, zero-width space, BOM and direction overrides. Joiners stay: Indian scripts and emoji need them. */
    private val invisible = Regex("[\\p{Cc}\\u200B\\uFEFF\\u2028\\u2029\\u202A-\\u202E\\u2066-\\u2069]")

    /**
     * What the field holds after [new] is typed or pasted over [old]. A value that was already too long
     * stays whole until it is edited, and then may only get shorter.
     */
    fun change(old: String, new: String, limit: Int, lines: Boolean = false): Change {
        if (new == old) return Change(new)
        val clean = invisible.replace(new) { if (lines && it.value == "\n") "\n" else if (it.value == "\n" || it.value == "\t") " " else "" }
        if (clean.length <= limit || clean.length < old.length) return Change(clean)
        if (old.length >= limit) return Change(old, shortened = clean.length > old.length + 1)
        val cut = cut(clean, limit)
        return Change(cut, shortened = clean.length - old.length > 1)
    }

    /** The first [limit] characters, ending before a letter or an emoji that would be cut in half. */
    fun cut(text: String, limit: Int): String {
        if (text.length <= limit) return text
        val letters = BreakIterator.getCharacterInstance().apply { setText(text) }
        val end = if (letters.isBoundary(limit)) limit else letters.preceding(limit)
        // An emoji joined with ZWJ, or a sign that waits for its next letter, is one picture to the reader.
        var at = end.coerceAtLeast(0)
        while (at > 0 && at < text.length && (text[at - 1] in JOINERS || text[at] in JOINERS)) at = letters.preceding(at).coerceAtLeast(0)
        return text.substring(0, at)
    }

    /** Shown for the last tenth of the limit only: "3,700 of 4,000". */
    fun counter(length: Int, limit: Int): String? =
        if (length * 10 < limit * 9) null else String.format(java.util.Locale.US, "%,d of %,d", length, limit)

    /** Other names of a saved food: at most ten, each cut like a name. */
    fun aliases(names: List<String>): List<String> = names.map { cut(it.trim(), SHORT_NAME) }.filter(String::isNotEmpty).take(ALIASES)

    fun validFoodAmount(amount: Double?): Boolean = amount != null && amount.isFinite() && amount > 0 && amount <= MAX_FOOD_AMOUNT

    /** ZWJ, variation selector, and the Indian viramas that join two consonants. */
    private const val JOINERS = "\u200D\uFE0F\u094D\u09CD\u0A4D\u0ACD\u0B4D\u0BCD\u0C4D\u0CCD\u0D4D"
}
