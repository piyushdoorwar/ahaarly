package com.piyushdoorwar.ahaarly.core.allergen

/** AW-05, AW-13: the ingredient text kept with a food: a label's whole list and its statements. */
object IngredientText {
    const val MAX = 5_000

    private val HEADING = Regex("""(?:\bingredients?\b|सामग्री)\s*[:\-]?\s*""", RegexOption.IGNORE_CASE)
    private val NEXT_HEADING = Regex(
        """^\s*(?:nutrition|per\s*100|serving|net\s*(?:wt|weight|quantity|content|volume)|fssai|lic\b|mfg|mfd|""" +
            """manufactured\s+(?:by|on)|marketed|packed|best\s+before|use\s+by|expiry|storage|store\s|directions|mrp|batch|customer)""",
        RegexOption.IGNORE_CASE)
    private val STATEMENT = Regex(
        """\b(?:may\s+(?:also\s+)?contain|contains|allergen|allergy|traces\s+of|facility|shared\s+equipment|not\s+suitable|free\s+from)\b""",
        RegexOption.IGNORE_CASE)

    /** LR-11: a photo with this heading and no nutrition table is an ingredients photo. */
    fun hasHeading(text: String): Boolean = HEADING.containsMatchIn(text)

    /** Joins a wrapped line to the next one; a finished sentence starts a new line. */
    private fun unwrap(lines: List<String>): String = lines.fold("") { text, line ->
        when {
            text.isEmpty() -> line
            text.endsWith(".") -> "$text\n$line"
            else -> "$text $line"
        }
    }

    /**
     * The whole ingredients block from its heading to the next heading, then every "Contains", "Allergen
     * information" and "May contain" statement elsewhere in the transcript; null when there is neither.
     */
    fun fromTranscript(text: String): String? {
        val lines = text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val used = mutableSetOf<Int>()
        val parts = mutableListOf<String>()
        val start = lines.indexOfFirst { HEADING.containsMatchIn(it) }
        if (start >= 0) {
            val block = mutableListOf(lines[start].substring(HEADING.find(lines[start])!!.range.last + 1))
            used += start
            var i = start + 1
            while (i < lines.size && !NEXT_HEADING.containsMatchIn(lines[i])) { block += lines[i]; used += i; i++ }
            unwrap(block.filter(String::isNotBlank)).takeIf(String::isNotBlank)?.let(parts::add)
        }
        var i = 0
        while (i < lines.size) {
            if (i !in used && STATEMENT.containsMatchIn(lines[i])) {
                val statement = mutableListOf(lines[i])
                // A statement wrapped after a comma or "and" carries on.
                while (statement.last().let { it.endsWith(",") || it.endsWith(" and", ignoreCase = true) } && i + 1 < lines.size) {
                    i++; statement += lines[i]
                }
                parts += unwrap(statement)
            }
            i++
        }
        return join(*parts.toTypedArray())
    }

    /** Distinct texts, one per line, within the stored limit; null when there is nothing. */
    fun join(vararg texts: String?): String? = texts.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        .distinct().joinToString("\n").take(MAX).takeIf(String::isNotEmpty)
}
