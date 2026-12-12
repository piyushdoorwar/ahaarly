package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StepsReadStateTest {
    private val today = LocalDate.parse("2026-12-11")
    private val zone = ZoneId.of("Asia/Kolkata")
    private val range = StepsRange(today, zone)
    private val ready = StepsReadState(1, range, SourceStatus.READY,
        mapOf(today.minusDays(1) to 8000L, today to 4000L))
    private val access = SourceStatus.LOADING

    @Test fun DH_20_manual_read_queries_only_today_to_now() = runBlocking {
        val now = Instant.parse("2026-12-11T11:00:00Z")
        val queries = mutableListOf<Pair<Instant, Instant>>()
        val result = readStepCounts(range, now, listOf(today)) { from, to ->
            queries += from to to
            4500L
        }
        assertEquals(listOf(DayBoundary.startOf(today, zone).toInstant() to now), queries)
        assertEquals(mapOf(today to 4500L), result)
    }

    @Test fun DH_20_manual_read_keeps_old_count_and_other_days_then_replaces_today() {
        val started = ready.begin(range, access, true)
        assertTrue(started.manual)
        assertEquals(ready.counts, started.counts)
        assertEquals(started, started.begin(range, access, true))
        assertEquals(started, started.begin(range, access, false))
        val done = started.finish(started.generation, range,
            StepsReadResult(SourceStatus.READY, mapOf(today to 4500L)), true, range, access)
        assertFalse(done.manual)
        assertEquals(SourceStatus.READY, done.status)
        assertEquals(4500L, done.counts[today])
        assertEquals("Steps updated.", done.manualNotice)
        assertEquals(8000L, done.counts[today.minusDays(1)])
    }

    @Test fun LK_19a_unchanged_manual_read_has_truthful_feedback() {
        val started = ready.begin(range, access, true)
        val done = started.finish(started.generation, range,
            StepsReadResult(SourceStatus.READY, mapOf(today to 4000L)), true, range, access)
        assertEquals("Steps unchanged in Health Connect.", done.manualNotice)
        assertNull(done.begin(range, access, false).manualNotice)
    }

    @Test fun DH_20_older_periodic_read_cannot_overwrite_manual_result() {
        val auto = ready.begin(range, access, false)
        val manual = auto.begin(range, access, true)
        val done = manual.finish(manual.generation, range,
            StepsReadResult(SourceStatus.READY, mapOf(today to 5000L)), true, range, access)
        assertEquals(done, done.finish(auto.generation, range,
            StepsReadResult(SourceStatus.READY, mapOf(today to 4100L)), false, range, access))
        assertEquals(done, done.cancel(auto.generation, ready))
    }

    @Test fun DH_20_empty_success_is_no_data_not_zero() {
        val started = ready.begin(range, access, true)
        val done = started.finish(started.generation, range,
            StepsReadResult(SourceStatus.READY, mapOf(today to null)), true, range, access)
        assertTrue(done.counts.containsKey(today))
        assertNull(done.counts[today])
        assertNull(done.manualError)
        assertEquals("Refreshed. No step data in Health Connect.", done.manualNotice)
        assertEquals(SourceStatus.READY, done.status)
    }

    @Test fun DH_20_transient_failure_retains_last_known_count_and_retry_feedback() {
        val started = ready.begin(range, access, true)
        val failed = started.finish(started.generation, range, StepsReadResult(SourceStatus.FAILED),
            true, range, access)
        assertEquals(ready.counts, failed.counts)
        assertEquals(SourceStatus.FAILED, failed.status)
        assertNotNull(failed.manualError)
        assertFalse(failed.manual)
        val retry = failed.begin(range, access, true)
        assertTrue(retry.manual)
        assertNull(retry.manualError)
    }

    @Test fun DH_20_permission_loss_clears_counts_and_invalidates_inflight_result() {
        val started = ready.begin(range, access, true)
        val result = StepsReadResult(SourceStatus.READY, mapOf(today to 5000L))
        val disabled = started.begin(range, SourceStatus.DISABLED, false)
        assertTrue(disabled.counts.isEmpty())
        assertFalse(disabled.manual)
        assertEquals(disabled, disabled.finish(started.generation, range, result, true, range, access))
        assertEquals(disabled, disabled.begin(range, SourceStatus.DISABLED, true))
        val revoked = started.finish(started.generation, range, StepsReadResult(SourceStatus.REVOKED),
            true, range, access)
        assertEquals(SourceStatus.REVOKED, revoked.status)
        assertTrue(revoked.counts.isEmpty())
        val lostDuringRead = started.finish(started.generation, range, result, true, range, SourceStatus.REVOKED)
        assertEquals(SourceStatus.REVOKED, lostDuringRead.status)
        assertTrue(lostDuringRead.counts.isEmpty())
    }

    @Test fun DH_20_food_day_or_zone_change_discards_stale_manual_results() {
        val started = ready.begin(range, access, true)
        val result = StepsReadResult(SourceStatus.READY, mapOf(today to 5000L))
        listOf(range.copy(today = today.plusDays(1)), range.copy(zone = ZoneId.of("UTC"))).forEach { next ->
            val done = started.finish(started.generation, range, result, true, next, access)
            assertEquals(next, done.range)
            assertTrue(done.counts.isEmpty())
            assertFalse(done.manual)
            val auto = started.begin(next, access, false)
            assertEquals(auto, auto.finish(started.generation, range, result, true, next, access))
        }
    }

    @Test fun DH_20_cancelled_read_clears_progress_and_keeps_previous_snapshot() {
        val started = ready.begin(range, access, true)
        val cancelled = started.cancel(started.generation, ready)
        assertFalse(cancelled.manual)
        assertEquals(ready.counts, cancelled.counts)
        assertEquals(SourceStatus.READY, cancelled.status)
        assertEquals(cancelled, cancelled.finish(started.generation, range,
            StepsReadResult(SourceStatus.READY, mapOf(today to 5000L)), true, range, access))
    }
}
