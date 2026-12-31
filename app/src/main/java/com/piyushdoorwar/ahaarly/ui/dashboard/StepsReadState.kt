package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class StepsRange(val today: LocalDate, val zone: ZoneId)
internal data class StepsReadResult(val status: SourceStatus, val counts: Map<LocalDate, Long?> = emptyMap())

/** DH-20: main-confined snapshot. A manual read supersedes an older periodic read. */
internal data class StepsReadState(
    val generation: Long = 0,
    val range: StepsRange? = null,
    val status: SourceStatus = SourceStatus.UNCHECKED,
    val counts: Map<LocalDate, Long?> = emptyMap(),
    val manual: Boolean = false,
    val manualError: String? = null,
    val manualNotice: String? = null,
) {
    fun begin(next: StepsRange, access: SourceStatus, manual: Boolean): StepsReadState {
        if (manual && (access != SourceStatus.LOADING || this.manual && range == next)) return this
        if (!manual && this.manual && range == next && access == SourceStatus.LOADING) return this
        val sameRange = range == next
        val keep = sameRange && access == SourceStatus.LOADING
        return StepsReadState(generation + 1, next,
            if (keep && status in setOf(SourceStatus.READY, SourceStatus.FAILED)) status else access,
            if (keep) counts else emptyMap(),
            manual && access == SourceStatus.LOADING)
    }

    fun finish(token: Long, readRange: StepsRange, result: StepsReadResult, wasManual: Boolean,
        currentRange: StepsRange, currentAccess: SourceStatus): StepsReadState {
        if (generation != token || range != readRange) return this
        if (readRange != currentRange) return StepsReadState(generation + 1, currentRange)
        if (currentAccess != SourceStatus.LOADING)
            return StepsReadState(generation + 1, currentRange, currentAccess)
        return when (result.status) {
            SourceStatus.READY -> copy(status = SourceStatus.READY, manual = false, manualError = null,
                counts = if (wasManual) counts + result.counts else result.counts,
                manualNotice = if (wasManual) stepRefreshNotice(counts[readRange.today], result.counts[readRange.today]) else null)
            SourceStatus.FAILED -> copy(status = SourceStatus.FAILED, manual = false,
                manualError = if (wasManual) {
                    if (counts[readRange.today] != null) "Couldn't refresh steps. Showing the last known count."
                    else "Couldn't refresh steps. Try again."
                } else null)
            else -> copy(status = result.status, counts = emptyMap(), manual = false,
                manualError = if (wasManual) "Step access is unavailable. Check Health Connect." else null)
        }
    }

    fun cancel(token: Long, previous: StepsReadState): StepsReadState =
        if (generation != token) this
        else if (previous.range == range) previous.copy(generation = generation + 1, manual = false,
            status = if (previous.status == SourceStatus.LOADING) SourceStatus.UNCHECKED else previous.status)
        else StepsReadState(generation + 1, range)
}

/**
 * DH-05a: each day is asked for whole, today included, because Health Connect counts only the share of a
 * record that lies inside the time asked for. Null aggregate means no data.
 */
internal suspend fun readStepCounts(range: StepsRange, dates: List<LocalDate>,
    query: suspend (Instant, Instant) -> Long?): Map<LocalDate, Long?> = dates.associateWith { day ->
    query(DayBoundary.startOf(day, range.zone).toInstant(), DayBoundary.endExclusive(day, range.zone).toInstant())
}

internal fun stepRefreshNotice(before: Long?, after: Long?): String = when {
    after == null -> "Refreshed. No step data in Health Connect."
    before == after -> "Steps unchanged in Health Connect."
    else -> "Steps updated."
}
