package com.piyushdoorwar.ahaarly.ui.dashboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeterFillTest {
    @Test fun `LK-81 a meter fills from empty only the first time its day is shown`() {
        val key = "CALORIES:2026-12-19:test"
        assertTrue(DashboardFills.firstView(key))
        assertFalse(DashboardFills.firstView(key))
        assertEquals(0f, meterStart(firstView = true, share = 0.6f, motion = true))
        assertEquals(0.6f, meterStart(firstView = false, share = 0.6f, motion = true))
        assertEquals("system animations off", 0.6f, meterStart(firstView = true, share = 0.6f, motion = false))
    }

    @Test fun `LK-81 the fill runs 400ms decelerate and an unchanged value does not move`() {
        val path = "src/main/java/com/piyushdoorwar/ahaarly/ui/dashboard/DashboardOverview.kt"
        val source = listOf(File(path), File("app", path)).first(File::exists).readText()
        assertTrue(source.contains("AhaarlyMotion.enter(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.PAGE)"))
        assertTrue(source.contains("if (fill.value == share) return@LaunchedEffect"))
        assertTrue(source.contains("progress = { fill.value },"))
    }
}
