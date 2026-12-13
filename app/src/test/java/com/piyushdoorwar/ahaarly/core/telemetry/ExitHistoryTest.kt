package com.piyushdoorwar.ahaarly.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ExitHistoryTest {
    private fun record(time: Long, pid: Int, kind: ExitHistory.Kind, screen: String = "dashboard",
                       version: String = "0.3.3") =
        ExitHistory.Record(time, pid, kind, ExitHistory.summary(version, screen))

    @Test fun OB_L7_first_opt_in_or_reset_establishes_baseline() {
        val events = listOf(record(90, 1, ExitHistory.Kind.ANR))
        assertEquals(ExitHistory.Read(100, emptyList()), ExitHistory.plan(null, 100, events))
        assertEquals(ExitHistory.Read(100, emptyList()), ExitHistory.plan(0, 100, events))
    }

    @Test fun OB_L7_counts_distinct_fresh_exits_by_reason_prior_version_and_screen() {
        val anr = record(101, 4, ExitHistory.Kind.ANR)
        val events = listOf(
            record(90, 1, ExitHistory.Kind.ANR), anr, anr,
            record(101, 5, ExitHistory.Kind.ANR),
            record(102, 6, ExitHistory.Kind.LOW_MEMORY, "day_chat", "0.3.4"),
            record(103, 7, ExitHistory.Kind.OTHER),
            record(201, 8, ExitHistory.Kind.ANR),
        )
        val plan = ExitHistory.plan(100, 200, events)
        assertEquals(103L, plan.checkpoint)
        assertEquals(listOf(
            TelemetryEvent("process_exit", "anr_exit", "dashboard", count = 2, exitVersion = "0.3.3"),
            TelemetryEvent("process_exit", "low_memory_exit", "day_chat", exitVersion = "0.3.4")
        ), plan.events)
        assertEquals(ExitHistory.Read(103, emptyList()), ExitHistory.plan(plan.checkpoint, 200, events))
        assertEquals(ExitHistory.Read(103, emptyList()), ExitHistory.plan(plan.checkpoint, 95, events))
    }

    @Test fun OB_L7_missing_summary_does_not_attribute_current_build_or_screen() {
        val records = listOf(
            ExitHistory.Record(10, 1, ExitHistory.Kind.ANR, null),
            ExitHistory.Record(11, 2, ExitHistory.Kind.ANR, "private|email@example.invalid".encodeToByteArray()),
            ExitHistory.Record(12, 3, ExitHistory.Kind.ANR, ByteArray(129)),
        )
        val event = ExitHistory.plan(9, 20, records).events.single()
        assertEquals("unknown", event.exitVersion)
        assertEquals("app", event.screen)
        assertEquals(3, event.count)
        val raw = event.copy(detail = "private", reason = "private", manufacturer = "private",
            frames = listOf(TelemetryStackFrame("private", "private")))
        val clean = requireNotNull(TelemetryScrubber.sanitizeEvent(raw))
        assertEquals(event, clean)
        val encoded = TelemetryScrubber.encodeEvent(clean)
        assertFalse(encoded.contains("private"))
        assertEquals(clean, TelemetryScrubber.decodeEvent(encoded))
        assertNull(TelemetryScrubber.sanitizeEvent(event.copy(count = 65)))
        assertNull(TelemetryScrubber.sanitizeEvent(event.copy(exitVersion = "private")))
    }

    @Test fun OB_L7_history_scan_is_bounded() {
        val records = (1..100).map { record(it.toLong(), it, ExitHistory.Kind.ANR) }
        val read = ExitHistory.plan(1, 1000, records)
        assertEquals(63, read.events.single().count)
        assertEquals(64L, read.checkpoint)
    }
}
