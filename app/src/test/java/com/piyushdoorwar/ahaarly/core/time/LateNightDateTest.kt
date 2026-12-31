package com.piyushdoorwar.ahaarly.core.time

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LateNightDateTest {
    private fun corrected(date: String, at: String): String? = OffsetDateTime.parse(at).let {
        LateNightDate.corrected(date, it.toInstant().toEpochMilli(), it.offset.totalSeconds)
    }

    @Test fun `DC-03b only 00 00 to 03 59 filed a day early moves`() {
        assertEquals("2026-12-08", corrected("2026-12-07", "2026-12-08T00:00:00+05:30"))
        assertEquals("2026-12-08", corrected("2026-12-07", "2026-12-08T03:59:59.999+05:30"))
        assertNull(corrected("2026-12-08", "2026-12-08T04:00:00+05:30"))
        assertNull(corrected("2026-12-07", "2026-12-07T23:59:00+05:30"))
    }

    @Test fun `DC-03b the stored offset decides, not the phone's zone now`() {
        // 01:00 in New York is 11:30 in India.
        assertEquals("2026-12-08", corrected("2026-12-07", "2026-12-08T01:00:00-05:00"))
        assertNull(corrected("2026-12-07", "2026-12-08T11:30:00+05:30"))
    }

    @Test fun `DC-03b a date already right, or wrong for another reason, stays`() {
        assertNull(corrected("2026-12-08", "2026-12-08T01:00:00+05:30"))
        assertNull(corrected("2026-12-01", "2026-12-08T01:00:00+05:30"))
        assertNull(corrected("not a date", "2026-12-08T01:00:00+05:30"))
        assertNull(LateNightDate.corrected("2026-12-07", Long.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test fun `DC-03b before 1970 and across a month end`() {
        assertEquals("1969-12-31", corrected("1969-12-30", "1969-12-31T02:00:00Z"))
        assertEquals("2027-01-01", corrected("2026-12-31", "2027-01-01T00:30:00+05:30"))
    }
}
