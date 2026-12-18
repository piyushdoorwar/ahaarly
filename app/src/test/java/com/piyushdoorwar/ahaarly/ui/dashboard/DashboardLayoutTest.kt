package com.piyushdoorwar.ahaarly.ui.dashboard

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardLayoutTest {
    private fun source(path: String): String {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/dashboard/$path"
        return listOf(File(relative), File("app", relative)).first { it.isFile }.readText()
    }

    @Test fun `DH-25 weekly nutrition cards open the food log from a header icon`() {
        val screen = source("DashboardScreen.kt")
        assertTrue(screen.contains("\"Open food log for \${selectedDay.format(dashboardDate)}\""))
        assertFalse(source("DashboardTrends.kt").contains("actions()"))
    }

    @Test fun `DH-26 the Dashboard shows no meal plan panel`() {
        val screen = source("DashboardScreen.kt")
        assertFalse(screen.contains("TodayPlanCard"))
        assertFalse(screen.contains("fixedPlan"))
    }

    @Test fun `PR-19 the Dashboard opens Daily targets with the flag icon, not a pencil`() {
        val screen = source("DashboardScreen.kt")
        assertTrue(screen.contains("TooltipIconButton(AppIcons.goals, \"Daily targets\""))
        assertFalse(screen.contains("\"Edit targets\""))
    }
}
