package com.piyushdoorwar.ahaarly.ui.settings

/** LK-27: optional targets are valid when blank; invalid values get an actionable reason. */
internal fun profileBlockReason(year: String, calories: String, protein: String, fluids: String, steps: String,
    currentYear: Int): String? {
    fun invalid(value: String, range: IntRange) =
        value.isNotBlank() && value.trim().toIntOrNull()?.let { it in range } != true
    return when {
        invalid(year, 1900..currentYear) -> "Enter a birth year between 1900 and $currentYear"
        invalid(calories, 500..10000) -> "Enter calories between 500 and 10000"
        invalid(protein, 1..1000) -> "Enter protein between 1 and 1000 g"
        invalid(fluids, 1..Int.MAX_VALUE) -> "Enter a positive whole-number fluid target"
        invalid(steps, 1..Int.MAX_VALUE) -> "Enter a positive whole-number step target"
        else -> null
    }
}
