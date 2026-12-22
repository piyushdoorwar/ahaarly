package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.dashboard.MetricDay
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieGoalDashboardTest {
    private val day = LocalDate.parse("2026-12-21")

    @Test fun `CG-16 Daily values marks a target that was automatic`() {
        val automatic = dashboardTargetLabel(MetricDay(day, 900.0, 1940, targetAutomatic = true), DashboardMetric.CALORIES)
        assertTrue(automatic, automatic.startsWith("Target 1"))
        assertTrue(automatic, automatic.endsWith("kcal (automatic)"))
        val fixed = dashboardTargetLabel(MetricDay(day, 900.0, 2000), DashboardMetric.CALORIES)
        assertFalse(fixed, fixed.contains("automatic"))
        assertEquals("No target recorded", dashboardTargetLabel(MetricDay(day, 900.0, null), DashboardMetric.CALORIES))
    }

    @Test fun `CG-16 Fixed mode has no Auto button, placeholder or Add your details`() {
        val fixed = AutoTargetState()
        assertEquals(null, fixed.autoLabel)
        assertFalse(fixed.pending || fixed.needsDetails || fixed.readFailed)
    }
}
