package com.piyushdoorwar.ahaarly.ui.settings

/** LK-89: the same sentences show under each field and beside Save. */
internal const val CALORIES_TARGET_ERROR = "Enter calories between 500 and 10000"
internal const val PROTEIN_TARGET_ERROR = "Enter protein between 1 and 1000 g"
internal const val FLUIDS_TARGET_ERROR = "Enter a positive whole-number fluid target"
internal const val STEPS_TARGET_ERROR = "Enter a positive whole-number step target"

/** LK-27: optional targets are valid when blank; invalid values get an actionable reason. */
internal fun profileBlockReason(year: String, calories: String, protein: String, fluids: String, steps: String,
    currentYear: Int): String? {
    fun invalid(value: String, range: IntRange) =
        value.isNotBlank() && com.piyushdoorwar.ahaarly.core.format.NumberText.whole(value)?.let { it in range } != true
    return when {
        invalid(year, 1900..currentYear) -> "Enter a birth year between 1900 and $currentYear"
        invalid(calories, 500..10000) -> CALORIES_TARGET_ERROR
        invalid(protein, 1..1000) -> PROTEIN_TARGET_ERROR
        invalid(fluids, 1..Int.MAX_VALUE) -> FLUIDS_TARGET_ERROR
        invalid(steps, 1..Int.MAX_VALUE) -> STEPS_TARGET_ERROR
        else -> null
    }
}
