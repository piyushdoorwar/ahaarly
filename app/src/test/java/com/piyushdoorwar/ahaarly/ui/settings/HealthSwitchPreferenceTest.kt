package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthSwitchPreferenceTest {
    private val all = DashboardSource.entries.map { HealthSwitchPreference.source(it) } +
        HealthSwitchPreference.DRINK_SYNC + HealthKind.entries.map { HealthSwitchPreference.shared(it) }

    @Test fun `LK-31 every Health Connect switch has its own stable key`() {
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.label }.toSet().size)
        assertEquals(HealthSwitchPreference.shared(HealthKind.WEIGHT), HealthSwitchPreference.shared(HealthKind.WEIGHT))
        assertEquals("weight sharing", HealthSwitchPreference.shared(HealthKind.WEIGHT).label)
    }

    @Test fun `LK-31 a Health Connect switch locks the others while it saves`() {
        val steps = HealthSwitchPreference.source(DashboardSource.STEPS)
        val saving = PreferenceWriteFeedback().start(steps)
        assertEquals(steps, saving.active)
        all.forEach { assertFalse(saving.canEdit(it)) }
        assertFalse(saving.canEdit(SettingsPreference.DIAGNOSTICS))
        assertEquals(saving, saving.start(HealthSwitchPreference.DRINK_SYNC))
    }

    @Test fun `LK-31 a failed switch save keeps an error for that switch and retry clears it`() {
        val sharing = HealthSwitchPreference.shared(HealthKind.ACTIVE_CALORIES)
        val failed = PreferenceWriteFeedback().start(sharing).fail(sharing)
        val failure = failed.failures.getValue(sharing)
        assertEquals("Couldn't save active calories burned sharing. Try again.", failure.message)
        assertFalse(failure.cleanupPending)
        assertTrue(failed.canEdit(sharing))
        assertNull(failed.failures[HealthSwitchPreference.DRINK_SYNC])
        assertEquals(PreferenceWriteFeedback(), failed.start(sharing, retry = true).succeed(sharing))
    }
}
