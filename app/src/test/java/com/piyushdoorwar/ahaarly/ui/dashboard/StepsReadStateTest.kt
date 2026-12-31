package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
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

    @Test fun DH_20_DH_05a_manual_read_queries_only_today_and_the_whole_of_it() = runBlocking {
        val queries = mutableListOf<Pair<Instant, Instant>>()
        val result = readStepCounts(range, listOf(today)) { from, to ->
            queries += from to to
            4500L
        }
        assertEquals(listOf(Instant.parse("2026-12-10T18:30:00Z") to Instant.parse("2026-12-11T18:30:00Z")), queries)
        assertEquals(mapOf(today to 4500L), result)
    }

    @Test fun DH_05a_a_record_for_the_whole_day_counts_in_full_at_any_hour() = runBlocking {
        // As Health Connect does it: a record counts by the share of its time that lies inside the range.
        val from = Instant.parse("2026-12-10T18:30:00Z")
        val to = Instant.parse("2026-12-11T18:29:00Z")
        val counts = readStepCounts(range, listOf(today)) { start, end ->
            val inside = java.time.Duration.between(maxOf(start, from), minOf(end, to)).toMillis()
            8000 * inside / java.time.Duration.between(from, to).toMillis()
        }
        assertEquals(8000L, counts[today])
    }

    @Test fun DH_05a_past_days_and_a_clock_change_are_read_from_midnight_to_midnight() = runBlocking {
        val london = ZoneId.of("Europe/London")
        val changed = LocalDate.parse("2026-10-25") // 25 hours
        val queries = mutableListOf<Pair<Instant, Instant>>()
        readStepCounts(StepsRange(changed, london), listOf(changed.minusDays(1), changed)) { a, b -> queries += a to b; null }
        assertEquals(listOf(Instant.parse("2026-10-23T23:00:00Z") to Instant.parse("2026-10-24T23:00:00Z"),
            Instant.parse("2026-10-24T23:00:00Z") to Instant.parse("2026-10-26T00:00:00Z")), queries)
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
