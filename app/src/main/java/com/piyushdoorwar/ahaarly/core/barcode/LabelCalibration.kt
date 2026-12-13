package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** LR-10: offline comparison against independently transcribed printed per-100 values.
 * Missing is not zero, and values from a different mass/volume basis are not comparable. */
@Serializable
internal data class CalibrationFixture(
    val id: String, val barcode: String, val photo: String, val basis: String,
    val printed: Map<String, Double>, val verified: Boolean,
    val rounding: Map<String, Double> = emptyMap(),
) {
    fun validate() {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,48}")) && canonicalBarcode(barcode) == barcode)
        require(photo.matches(Regex("[A-Za-z0-9_-]{1,80}\\.jpg")))
        require(verified && basis in setOf("g", "ml"))
        require(NutrientCatalog.required.all { it.key in printed })
        require(printed.all { (k, v) -> NutrientCatalog[k]?.let { v.isFinite() && v in 0.0..it.max } == true })
        require(rounding.all { (k, v) -> k in printed && v.isFinite() && v >= 0 && v <= 1.0 })
    }
}

internal enum class CalibrationPath(val key: String) {
    RULES("ocr_rules"), TEXT("claude_text"), IMAGE("claude_image")
}

@Serializable
internal data class CalibrationUsage(
    val model: String, val input: Long, val output: Long, val cacheRead: Long, val cacheWrite: Long,
    val promptVersion: String,
)

internal data class CalibrationRead(
    val basis: String?, val values: Map<String, Double>, val outcome: String,
    val usage: CalibrationUsage? = null,
)

@Serializable
internal data class CalibrationResult(
    val fixtureId: String, val path: String, val outcome: String, val basisMatches: Boolean,
    val expectedFields: Int, val matched: List<String>, val missing: List<String>,
    val wrong: List<String>, val unverified: List<String>, val absoluteErrors: Map<String, Double>,
    val printedEnergyResidual: Double?, val readEnergyResidual: Double?,
    val elapsedMs: Long, val usage: CalibrationUsage?,
)

internal object LabelCalibration {
    fun validateBatch(fixtures: List<CalibrationFixture>) {
        require(fixtures.size == 50) { "LR-10 requires 50 independently verified packs" }
        fixtures.forEach { it.validate() }
        require(fixtures.map { it.id }.distinct().size == 50 &&
            fixtures.map { it.barcode }.distinct().size == 50 &&
            fixtures.map { it.photo }.distinct().size == 50) { "Duplicate calibration pack or photo" }
    }

    fun rules(reading: LabelReading): CalibrationRead {
        val capture = reading.capture ?: return CalibrationRead(null, emptyMap(),
            if (reading.isLabel) "rules_rejected" else "no_label")
        return CalibrationRead(capture.basis?.value?.unit,
            capture.per100.mapValues { it.value.value }, "read")
    }

    private fun residual(values: Map<String, Double>): Double? {
        val kcal = values["kcal"] ?: return null
        val protein = values["protein_g"] ?: return null
        val carbs = values["carbs_g"] ?: return null
        val fat = values["fat_g"] ?: return null
        return abs(kcal - (4 * protein + 4 * carbs + 9 * fat))
    }

    fun compare(fixture: CalibrationFixture, path: CalibrationPath, read: CalibrationRead, elapsedMs: Long): CalibrationResult {
        fixture.validate()
        require(elapsedMs >= 0)
        val basisMatches = fixture.basis == read.basis
        val matched = mutableListOf<String>()
        val missing = mutableListOf<String>()
        val wrong = mutableListOf<String>()
        val errors = linkedMapOf<String, Double>()
        fixture.printed.toSortedMap().forEach { (key, truth) ->
            val actual = read.values[key]
            when {
                !basisMatches || actual == null -> missing += key
                !actual.isFinite() || actual < 0 -> wrong += key
                else -> {
                    val delta = abs(actual - truth)
                    errors[key] = delta
                    if (delta <= (fixture.rounding[key] ?: 0.0) + 1e-6) matched += key else wrong += key
                }
            }
        }
        return CalibrationResult(fixture.id, path.key, read.outcome, basisMatches, fixture.printed.size,
            matched, missing, wrong, (read.values.keys - fixture.printed.keys).sorted(), errors,
            residual(fixture.printed), if (basisMatches) residual(read.values) else null, elapsedMs, read.usage)
    }
}
