package com.piyushdoorwar.ahaarly.core.goal

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** CG-23..CG-26: the two Personal information measurements. */
enum class BodyKind(val label: String, val spokenName: String, val unit: String, val spokenUnit: String, val range: String) {
    WEIGHT("Weight", "weight", "kg", "kilograms", "30 to 250 kg"),
    HEIGHT("Height", "height", "cm", "centimetres", "120 to 230 cm");

    fun valid(value: Double?): Boolean = if (this == WEIGHT) CalorieGoal.validWeight(value) else CalorieGoal.validHeight(value)
}

/** What one field shows: its text, the lines under it, and how focus treats it. */
data class BodyFieldView(
    val text: String,
    val lines: List<String> = emptyList(),
    /** CG-25: a Health Connect reading is in the field, so focusing it selects the whole value. */
    val showsReading: Boolean = false,
    /** CG-25: an emptied reading comes back when the field loses focus. */
    val restoresOnBlur: Boolean = false,
    val spoken: String = "",
)

/** The Profile value a Save stores: [retyped] dates an unchanged number again (CG-25). */
data class BodyTyped(val value: Double?, val retyped: Boolean = false)

/**
 * CG-23..CG-27: Weight and Height show the value in force, and only a number the user changes becomes a
 * Profile value. `draft` is what the user typed; null means the field is untouched.
 */
object BodyField {
    fun measureText(value: Double): String =
        BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().let {
            if (it.scale() < 0) it.setScale(0) else it
        }.toPlainString()

    /** CG-23: a shown weight always has one decimal; a height only when it is not zero. */
    fun shownText(kind: BodyKind, value: Double): String =
        if (kind == BodyKind.WEIGHT) BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).toPlainString()
        else measureText(value)

    /** A weight or height typed with at most one decimal, with either decimal mark. */
    fun parse(text: String): Double? =
        com.piyushdoorwar.ahaarly.core.format.IndianDigits.toLatin(text.trim()).replace(',', '.').takeIf { it.matches(Regex("[0-9]{1,3}(\\.[0-9])?")) }?.toDouble()

    private fun inForce(kind: BodyKind, saved: Reading?, readings: List<Reading>): MeasureChoice? =
        CalorieGoal.chooseMeasure(readings, saved, kind::valid)

    private fun newestReading(kind: BodyKind, readings: List<Reading>): MeasureChoice? =
        CalorieGoal.chooseMeasure(readings, null, kind::valid)

    /** "18 Dec", with the year outside the current one; in the reading's own zone when it has one. */
    fun date(atEpochMs: Long, offsetSeconds: Int?, today: LocalDate, zone: ZoneId, spoken: Boolean = false): String {
        val at = offsetSeconds?.let { ZoneOffset.ofTotalSeconds(it) } ?: zone
        val day = Instant.ofEpochMilli(atEpochMs).atZone(at).toLocalDate()
        val month = if (spoken) "MMMM" else "MMM"
        val pattern = if (day.year == today.year) "d $month" else "d $month yyyy"
        return day.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
    }

    fun view(
        kind: BodyKind, draft: String?, saved: Reading?, readings: List<Reading>, today: LocalDate, zone: ZoneId,
    ): BodyFieldView {
        val current = inForce(kind, saved, readings)
        fun offsetOf(choice: MeasureChoice) = if (choice.source == MeasureSource.HEALTH_CONNECT)
            readings.firstOrNull { it.atEpochMs == choice.atEpochMs }?.offsetSeconds
        else null
        fun day(choice: MeasureChoice, spoken: Boolean = false) = date(choice.atEpochMs, offsetOf(choice), today, zone, spoken)
        // CG-24: retyping the shown number changes nothing, so the source line stays.
        if (draft == null || (current != null && parse(draft) == current.value)) {
            val text = draft ?: current?.let { shownText(kind, it.value) }.orEmpty()
            if (current == null) {
                val outOfRange = saved == null && readings.isNotEmpty()
                val lines = if (outOfRange) listOf(
                    "Health Connect's reading is outside ${kind.range}. Enter your ${kind.spokenName}.") else emptyList()
                return BodyFieldView(text, lines, spoken = spoken(kind, text, lines))
            }
            val fromReading = current.source == MeasureSource.HEALTH_CONNECT
            val source = if (fromReading) "From Health Connect" else "Entered by you"
            val lines = mutableListOf("$source, ${day(current)}")
            val older = if (fromReading) null else newestReading(kind, readings)
            if (older != null && older.value != current.value) lines +=
                "Health Connect has ${shownText(kind, older.value)} ${kind.unit} from ${day(older)}. Your newer entry is used."
            val heard = listOf("$source, ${day(current, spoken = true)}") + lines.drop(1)
            return BodyFieldView(text, lines, showsReading = fromReading && draft == null,
                spoken = spoken(kind, text, heard))
        }
        if (draft.isBlank()) {
            val removing = current?.source == MeasureSource.PROFILE
            val lines = when {
                !removing -> emptyList()
                else -> listOf(newestReading(kind, readings)?.let {
                    "Saving will use Health Connect: ${shownText(kind, it.value)} ${kind.unit}, ${day(it)}"
                } ?: "Saving will remove your entry")
            }
            return BodyFieldView(draft, lines, restoresOnBlur = !removing, spoken = spoken(kind, draft, lines))
        }
        return BodyFieldView(draft, spoken = spoken(kind, draft, emptyList()))
    }

    private fun spoken(kind: BodyKind, text: String, lines: List<String>): String {
        val value = listOf(kind.label, kind.spokenUnit, text.ifBlank { "empty" })
        val heard = lines.map { it.replaceFirst("From ", "from ").replaceFirst("Entered ", "entered ") }
        return (value + heard).joinToString(", ")
    }

    /** CG-24, CG-25: what Save stores in the Profile for this field. */
    fun typedToSave(kind: BodyKind, draft: String?, saved: Reading?, readings: List<Reading>): BodyTyped {
        val kept = BodyTyped(saved?.value)
        if (draft == null) return kept
        val current = inForce(kind, saved, readings)
        if (draft.isBlank()) return if (current?.source == MeasureSource.PROFILE) BodyTyped(null) else kept
        val value = parse(draft) ?: return kept
        if (current != null && value == current.value) return kept
        return BodyTyped(value, retyped = value == saved?.value)
    }
}
