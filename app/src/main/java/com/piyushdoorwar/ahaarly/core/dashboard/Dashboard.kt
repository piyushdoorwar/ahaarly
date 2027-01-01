package com.piyushdoorwar.ahaarly.core.dashboard

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import java.time.LocalDate
import kotlinx.serialization.Serializable

enum class DashboardSource(val label: String) {
    NUTRITION("Nutrition from Health Connect"),
    HYDRATION("Drinks from Health Connect"),
    STEPS("Steps from Health Connect"),
}

internal enum class SourceStatus(val connectionAction: String? = null) {
    UNCHECKED, DISABLED("Connect"), UNAVAILABLE, REVOKED("Reconnect"), LOADING, READY, FAILED,
}

internal enum class SourceHeaderAction { CONNECT, RETRY, UNAVAILABLE }

/** DH-18: unchecked/loading figures, and unavailable steps, use the same muted placeholder. */
internal fun usesMetricPlaceholder(source: DashboardSource, state: SourceStatus, actual: Double?): Boolean =
    actual == null && (state == SourceStatus.UNCHECKED || state == SourceStatus.LOADING ||
        source == DashboardSource.STEPS && state != SourceStatus.READY)

internal val SourceStatus?.headerAction: SourceHeaderAction?
    get() = when (this) {
        SourceStatus.DISABLED, SourceStatus.REVOKED -> SourceHeaderAction.CONNECT
        SourceStatus.FAILED -> SourceHeaderAction.RETRY
        SourceStatus.UNAVAILABLE -> SourceHeaderAction.UNAVAILABLE
        else -> null
    }

internal data class DashboardConnection(
    val available: Boolean, val granted: Set<DashboardSource>?, val needsUpdate: Boolean = false,
)

internal fun dashboardSourceStatus(
    source: DashboardSource, enabled: Set<DashboardSource>?, connection: DashboardConnection?,
): SourceStatus = when {
    enabled == null || connection == null -> SourceStatus.UNCHECKED
    !connection.available -> SourceStatus.UNAVAILABLE
    source !in enabled -> SourceStatus.DISABLED
    connection.granted == null -> SourceStatus.FAILED
    source !in connection.granted -> SourceStatus.REVOKED
    else -> SourceStatus.LOADING
}

@Serializable
data class DailyTargets(
    val calories: Int? = null,
    val protein: Int? = null,
    val fluids: Int? = null,
    val steps: Int? = null,
    /** DH-09a, CG-16: the calorie target for this date was the automatic goal. */
    val caloriesAutomatic: Boolean = false,
    /** PT-18: the protein target for this date was the automatic one (its low end). */
    val proteinAutomatic: Boolean = false,
)

@Serializable
data class DashboardPreferences(
    val targets: Map<String, DailyTargets> = emptyMap(),
    val bottleMl: Double? = null,
    val glassMl: Double = 250.0,
) {
    val quickGlassMl: Double get() = glassMl.takeIf(::validDrinkMl) ?: 250.0
    fun targetsOn(date: LocalDate): DailyTargets =
        targets.entries.filter { it.key <= date.toString() }.maxByOrNull { it.key }?.value ?: DailyTargets()

    fun withTargets(date: LocalDate, value: DailyTargets): DashboardPreferences =
        if (value == targetsOn(date)) this else copy(targets = targets + (date.toString() to value))
}

data class ExternalRecord<T>(val app: String, val id: String, val value: T)

fun <T> otherRecords(records: List<ExternalRecord<T>>, ownApp: String): List<T> =
    records.asSequence().filter { it.app != ownApp }.distinctBy { it.app to it.id }.map { it.value }.toList()

data class ReportedNutrient(val amount: Double, val isPartial: Boolean)

fun sumNutrients(rows: List<Map<String, Double>>): Map<String, ReportedNutrient> =
    rows.flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, amounts) ->
        ReportedNutrient(amounts.sum(), amounts.size < rows.size)
    }

fun dashboardDates(today: LocalDate): List<LocalDate> = (6L downTo 0L).map(today::minusDays)

data class MetricDay(val date: LocalDate, val actual: Double?, val target: Int?, val targetAutomatic: Boolean = false)

data class WeeklyInsight(val average: Double?, val dataDays: Int, val targetDays: Int, val reachedDays: Int)

fun weeklyInsight(points: List<MetricDay>, today: LocalDate): WeeklyInsight {
    val completed = points.filter { it.date < today }
    val values = completed.mapNotNull { it.actual }
    val comparable = completed.filter { it.actual != null && it.target != null }
    return WeeklyInsight(
        values.takeIf { it.isNotEmpty() }?.average(), values.size, comparable.size,
        comparable.count { requireNotNull(it.actual) >= requireNotNull(it.target) },
    )
}

/** DH-54..57: what the calories card's left column shows on Last 7 days. */
sealed interface WeeklyBalance {
    /** DH-57: no completed day has a calorie amount. */
    data object NoData : WeeklyBalance
    /** DH-57: no completed day has both an amount and a target, so the daily average stays. */
    data object Average : WeeklyBalance
    /** DH-55, DH-56: [eaten] against [target] over the [days] counted out of [completed]. */
    data class Result(val eaten: Long, val target: Long, val days: Int, val completed: Int) : WeeklyBalance {
        private val difference get() = eaten - target
        /** DH-56: 5% of the target total or less, either way. */
        val onTrack: Boolean get() = 20 * abs(difference) <= target

        private fun whole(value: Long, locale: Locale) = NumberFormat.getIntegerInstance(locale).format(value)

        fun headline(locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String = if (onTrack) "On track"
            else "${whole(abs(difference), locale)} ${if (difference < 0) "under" else "over"}"

        fun amounts(locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String =
            "${whole(eaten, locale)} of ${whole(target, locale)} kcal"

        val coverage: String get() = "$days of $completed days"

        /** DH-58: TalkBack reads the column as one item. */
        fun spoken(locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String {
            val result = if (onTrack) "on track"
                else "${whole(abs(difference), locale)} kilocalories ${if (difference < 0) "under" else "over"}"
            return "Weekly balance, $result, ${whole(eaten, locale)} of ${whole(target, locale)} kilocalories, $coverage"
        }
    }
}

/** DH-55: only completed days with both an amount (0 included) and a recorded target are counted. */
fun weeklyBalance(points: List<MetricDay>, today: LocalDate): WeeklyBalance {
    val completed = points.filter { it.date < today }
    if (completed.all { it.actual == null }) return WeeklyBalance.NoData
    val counted = completed.filter { it.actual != null && it.target != null }
    if (counted.isEmpty()) return WeeklyBalance.Average
    val eaten = counted.sumOf { BigDecimal.valueOf(requireNotNull(it.actual)) }.setScale(0, RoundingMode.HALF_UP)
    return WeeklyBalance.Result(eaten.toLong(), counted.sumOf { requireNotNull(it.target).toLong() }, counted.size, completed.size)
}

const val MAX_DRINK_ML = 100_000.0
fun validDrinkMl(value: Double?): Boolean = value != null && value.isFinite() && value > 0 && value <= MAX_DRINK_ML
