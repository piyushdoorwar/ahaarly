package com.piyushdoorwar.ahaarly.core.health

import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NutritionRetrySelectionTest {
    private val first = LocalDate.parse("2026-12-10")
    private val second = first.plusDays(1)
    private val third = second.plusDays(1)

    @Test fun HC_20_HC_20a_only_confirmed_failed_and_pending_deletion_are_retryable() {
        assertEquals(NutritionRetryOperation.WRITE, NutritionRetrySelection.operation("confirmed"))
        assertEquals(NutritionRetryOperation.WRITE, NutritionRetrySelection.operation("sync_failed"))
        assertEquals(NutritionRetryOperation.DELETE, NutritionRetrySelection.operation("pending_delete"))
        listOf("synced", "proposed", "edited", "discarded", "local", "pending", "", "unknown").forEach {
            assertNull(it, NutritionRetrySelection.operation(it))
        }
    }

    @Test fun HC_20a_SQL_selection_matches_core_rule() {
        val sqlStates = NutritionRetrySelection.SQL_STATUSES.split(",").map { it.trim().trim('\'') }.toSet()
        assertEquals(setOf("confirmed", "sync_failed", "pending_delete"), sqlStates)
        val candidates = sqlStates + setOf("synced", "proposed", "edited", "discarded", "unknown")
        assertEquals(sqlStates, candidates.filter { NutritionRetrySelection.operation(it) != null }.toSet())
    }

    @Test fun HC_20a_affected_days_are_unique_chronological_and_include_current_day() {
        assertEquals(listOf(first, second, third), NutritionRetrySelection.affectedDays(
            listOf(third.toString(), first.toString(), second.toString(), first.toString())))
        assertTrue(NutritionRetrySelection.affectedDays(emptyList()).isEmpty())
    }

    @Test fun HC_20a_retry_reads_fresh_snapshot_once_and_attempts_each_day_once() = runBlocking {
        var databaseDates = listOf(first.toString())
        val loadDates: suspend () -> Iterable<String> = { databaseDates }
        databaseDates = listOf(third.toString(), second.toString(), third.toString())
        var loads = 0
        val attempted = mutableListOf<LocalDate>()
        val failed = NutritionRetrySelection.retryAffectedDays({ loads++; loadDates() }) { day ->
            attempted += day
            databaseDates = listOf(first.toString())
        }
        assertEquals(1, loads)
        assertEquals(listOf(second, third), attempted)
        assertTrue(failed.isEmpty())
    }

    @Test fun HC_20a_isolated_day_failure_does_not_skip_remaining_days() = runBlocking {
        val attempted = mutableListOf<LocalDate>()
        val failed = NutritionRetrySelection.retryAffectedDays(
            { listOf(third.toString(), first.toString(), second.toString()) }) { day ->
            attempted += day
            if (day == first) error("local retry failed")
        }
        assertEquals(listOf(first, second, third), attempted)
        assertEquals(listOf(first), failed)
    }

    @Test fun HC_20a_cancellation_stops_retry_and_propagates() = runBlocking {
        val attempted = mutableListOf<LocalDate>()
        try {
            NutritionRetrySelection.retryAffectedDays({ listOf(first.toString(), second.toString()) }) { day ->
                attempted += day
                throw CancellationException("cancel")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
        assertEquals(listOf(first), attempted)
    }

    @Test fun HC_20a_empty_snapshot_does_not_retry_any_day() = runBlocking {
        assertTrue(NutritionRetrySelection.retryAffectedDays({ emptyList() }) {
            fail("Unexpected retry")
        }.isEmpty())
    }
}
