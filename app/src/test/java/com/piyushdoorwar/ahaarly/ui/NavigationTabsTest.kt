package com.piyushdoorwar.ahaarly.ui

import com.piyushdoorwar.ahaarly.isRememberedTabRoute
import com.piyushdoorwar.ahaarly.visibleTabFor
import com.piyushdoorwar.ahaarly.tabFor
import com.piyushdoorwar.ahaarly.tabRoute
import com.piyushdoorwar.ahaarly.ui.components.AppTab
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavigationTabsTest {
    @Test fun `NV-01 five tabs in fixed order with Chat in the centre`() {
        assertEquals(listOf("Dashboard", "Food log", "Chat", "Meal plan", "Profile"), AppTab.entries.map { it.label })
        assertEquals(AppTab.CHAT, AppTab.entries[2])
    }

    @Test fun `NV-02 each tab root belongs to its own tab and Chat is the start screen`() {
        AppTab.entries.forEach { tab -> assertEquals(tab, tabFor(tabRoute(tab) ?: "day")) }
        assertNull(tabRoute(AppTab.CHAT))
    }

    @Test fun `NV-05 NV-06 My Foods and dated logs stay on Food log, Settings stays on Profile`() {
        assertEquals(AppTab.FOOD_LOG, tabFor("my_foods"))
        assertEquals(AppTab.FOOD_LOG, tabFor("food_log/{date}"))
        assertEquals(AppTab.PROFILE, tabFor("settings"))
        assertEquals(AppTab.CHAT, tabFor("day_from_log"))
    }

    @Test fun `NV-02 pages opened from a tab screen hide the bar`() {
        listOf("credits", "backup", "food_editor_chat", "usage", "health_connect", "voucher_redemption", "catalog_seed", null)
            .forEach { assertNull(tabFor(it)) }
    }
    @Test fun `NV-15 only canonical tab roots may be remembered`() {
        AppTab.entries.forEach { assertTrue(isRememberedTabRoute(tabRoute(it) ?: "day")) }
        listOf("settings", "credits", "backup", "health_connect", "food_editor_chat", "my_foods", "day_from_log", "food_log/{date}")
            .forEach { assertFalse(it, isRememberedTabRoute(it)) }
    }

    @Test fun `NV-15 profile connection pages allow one tap back to Profile but Chat credits do not`() {
        listOf("credits", "backup", "health_connect", "usage").forEach {
            assertEquals(AppTab.PROFILE, visibleTabFor(it, true))
            assertNull(visibleTabFor(it, false))
        }
        assertNull(visibleTabFor("food_editor_chat", true))
    }

    @Test fun `PR-19 NV-15 Daily targets from the Dashboard is a Dashboard page and never remembered`() {
        assertEquals(AppTab.DASHBOARD, tabFor("dashboard_targets"))
        assertFalse(isRememberedTabRoute("dashboard_targets"))
    }
}
