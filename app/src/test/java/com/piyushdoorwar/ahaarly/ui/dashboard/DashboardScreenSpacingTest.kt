package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import org.junit.Assert.assertEquals
import androidx.compose.ui.unit.dp
import org.junit.Test

class DashboardScreenSpacingTest {
    @Test
    fun `LK-33 and DH-27 Today and Last 7 days share one xl rhythm`() {
        assertEquals(AhaarlySpacing.xl, dashboardSectionSpacing(null, DashboardPeriod.TODAY))
        assertEquals(AhaarlySpacing.xl, dashboardSectionSpacing(null, DashboardPeriod.WEEK))
        assertEquals(AhaarlySpacing.xl, dashboardSectionSpacing(DashboardSource.NUTRITION, DashboardPeriod.TODAY))
    }

    @Test
    fun `DH-27 the selector sits 12dp under the band and 24dp above the first card`() {
        assertEquals(12.dp, DashboardBandToSelectorGap)
        assertEquals(12.dp, AhaarlySpacing.xl - DashboardBandToSelectorGap)
    }
}
