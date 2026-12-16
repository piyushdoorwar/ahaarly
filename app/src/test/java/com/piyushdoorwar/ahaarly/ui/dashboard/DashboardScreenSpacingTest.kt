package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardScreenSpacingTest {
    @Test
    fun `LK-33 dashboard sections use xl spacing and weekly cards use m spacing`() {
        assertEquals(AhaarlySpacing.xl, dashboardSectionSpacing(null, DashboardPeriod.TODAY))
        assertEquals(AhaarlySpacing.m, dashboardSectionSpacing(null, DashboardPeriod.WEEK))
        assertEquals(AhaarlySpacing.xl, dashboardSectionSpacing(DashboardSource.NUTRITION, DashboardPeriod.TODAY))
    }
}
