package com.piyushdoorwar.ahaarly.core.health

import java.time.LocalDate
import kotlinx.coroutines.CancellationException

internal enum class NutritionRetryOperation { WRITE, DELETE }

/** HC-20: share eligibility between Room, date navigation and per-day retries. */
internal object NutritionRetrySelection {
    private const val CONFIRMED = "confirmed"
    private const val SYNC_FAILED = "sync_failed"
    private const val PENDING_DELETE = "pending_delete"

    // Compile-time SQL fragment so Room can retain an efficient filtered observable query.
    const val SQL_STATUSES = "'$CONFIRMED', '$SYNC_FAILED', '$PENDING_DELETE'"

    fun operation(status: String): NutritionRetryOperation? = when (status) {
        CONFIRMED, SYNC_FAILED -> NutritionRetryOperation.WRITE
        PENDING_DELETE -> NutritionRetryOperation.DELETE
        else -> null
    }

    fun affectedDays(dates: Iterable<String>): List<LocalDate> =
        dates.map(LocalDate::parse).distinct().sorted()

    /** Load once at action start, attempt each day once, and preserve cancellation. */
    suspend fun retryAffectedDays(
        loadDates: suspend () -> Iterable<String>,
        retryDay: suspend (LocalDate) -> Unit,
    ): List<LocalDate> {
        val failed = mutableListOf<LocalDate>()
        val loaded = affectedDays(loadDates())
        for (day in loaded) {
            try {
                retryDay(day)
            } catch (e: CancellationException) {
                throw e
            } catch (_: HealthConnectBusy) {
                // HC-22: the other days would only be refused too; the next retry starts again here.
                return failed + loaded.dropWhile { it != day }
            } catch (_: Exception) {
                failed += day
            }
        }
        return failed
    }
}
