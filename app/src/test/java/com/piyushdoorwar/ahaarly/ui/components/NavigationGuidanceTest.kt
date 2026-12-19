package com.piyushdoorwar.ahaarly.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationGuidanceTest {
    private fun trail(vararg visits: AppTab) = TabTrail().also { t -> visits.forEach(t::visit) }

    @Test fun NV_14_back_returns_to_the_previous_tab_then_chat_then_leaves() {
        val t = trail(AppTab.FOOD_LOG, AppTab.PROFILE)
        assertEquals(AppTab.FOOD_LOG, t.previous)
        assertEquals(AppTab.FOOD_LOG, t.back())
        assertEquals(AppTab.CHAT, t.back())
        assertNull(t.previous)
        assertNull(t.back())
    }

    @Test fun NV_14_reopening_a_tab_moves_it_to_the_end_and_chat_clears_the_trail() {
        val t = trail(AppTab.FOOD_LOG, AppTab.DASHBOARD, AppTab.FOOD_LOG)
        assertEquals(listOf(AppTab.CHAT, AppTab.DASHBOARD, AppTab.FOOD_LOG), t.tabs)
        t.visit(AppTab.FOOD_LOG)
        assertEquals(3, t.tabs.size)
        t.visit(AppTab.CHAT)
        assertEquals(listOf(AppTab.CHAT), t.tabs)
    }

    @Test fun NB_13_only_a_change_between_two_tab_roots_is_a_tab_switch() {
        assertTrue(NavMotion.isTabSwitch("food_log/{date}", "profile"))
        assertTrue(NavMotion.isTabSwitch("day", "dashboard"))
        assertFalse(NavMotion.isTabSwitch("profile", "settings"))
        assertFalse(NavMotion.isTabSwitch("profile", "profile"))
        assertFalse(NavMotion.isTabSwitch("day_from_log", "food_log/{date}"))
    }

    private fun source(path: String) = File("src/main/java/com/piyushdoorwar/ahaarly/$path").readText()

    @Test fun `NB-01 LK-74 one 200ms fade through with a 0_98 scale, set on the NavHost`() {
        val motion = source("ui/components/NavMotion.kt")
        val activity = source("MainActivity.kt")
        assertFalse(activity.contains("DefaultNavTransitions"))
        assertEquals(70, NavMotion.EXIT_MS)
        assertEquals(130, NavMotion.ENTER_MS)
        assertEquals(200, NavMotion.EXIT_MS + NavMotion.ENTER_MS)
        assertTrue(motion.contains("initialScale = AhaarlyMotion.TAB_SCALE"))
        listOf("scaleOut", "slideIntoContainer", "slideOutOfContainer").forEach { assertFalse(it, motion.contains(it)) }
        assertEquals(3, Regex("NavMotion\\.enter\\(motion, initialState\\.destination\\.route, targetState\\.destination\\.route\\)").findAll(activity).count())
        assertEquals(3, Regex("NavMotion\\.exit\\(motion, initialState\\.destination\\.route, targetState\\.destination\\.route\\)").findAll(activity).count())
        listOf("enterTransition", "exitTransition", "popEnterTransition", "popExitTransition",
            "predictivePopEnterTransition", "predictivePopExitTransition").forEach {
            assertTrue(it, activity.contains("$it = {"))
        }
    }

    @Test fun `LK-76 Profile, Settings and the pages they open share the X axis and nothing else does`() {
        assertEquals(1, NavMotion.axis("profile", "settings"))
        assertEquals(1, NavMotion.axis("settings", "backup"))
        assertEquals(-1, NavMotion.axis("credits", "settings"))
        assertEquals(-1, NavMotion.axis("voucher_redemption", "credits"))
        assertNull(NavMotion.axis("day", "dashboard"))
        assertNull(NavMotion.axis("profile", "day"))
        assertNull(NavMotion.axis("credits", "usage"))
        assertTrue(source("ui/settings/ProfileScreen.kt").contains("ScreenFade(section, axis = {"))
        assertTrue(source("ui/onboarding/OnboardingScreen.kt").contains("AxisContent(progress.step,"))
    }

    @Test fun `LK-75 a My Foods row and a Dashboard card grow into the page they open`() {
        val foods = source("ui/foods/MyFoodsScreen.kt")
        assertEquals(2, Regex("growsIntoPage\\(\"food:\" \\+ (ref|selected)\\.id\\)").findAll(foods).count())
        val dashboard = source("ui/dashboard/DashboardScreen.kt")
        assertEquals(2, Regex("growsIntoPage\\(\"dashboard:nutrition\"\\)").findAll(dashboard).count())
        assertEquals(2, Regex("growsIntoPage\\(\"dashboard:hydration\"\\)").findAll(dashboard).count())
        val motion = source("ui/components/NavMotion.kt")
        assertTrue(motion.contains("AhaarlyMotion.inPlace(AhaarlyMotion.TRANSFORM)"))
        assertTrue("plain fade where shared elements are off (LK-82)", motion.contains("appTransitionKind() != TransitionKind.SHARED"))
    }

    @Test fun UC_16_every_filter_chip_goes_through_the_shared_chip() {
        val offenders = File("src/main/java/com/piyushdoorwar/ahaarly").walkTopDown().filter { it.extension == "kt" }
            .filter { it.name != "SelectableChip.kt" }
            .filter { Regex("(?<![A-Za-z])FilterChip\\(").containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertTrue(offenders.toString(), offenders.isEmpty())
    }

    @Test fun UC_18_empty_states_say_what_to_do_next() {
        assertTrue(source("ui/day/FoodLogScreen.kt").contains("Tell the chat what you ate, or add food from its + menu."))
        assertTrue(source("ui/dashboard/DrinkLogScreen.kt").contains("No drinks logged. Tap + to add one."))
        assertTrue(source("ui/settings/UsageScreen.kt").contains("No AI requests yet"))
        // UL-09: Usage never shows a model name or token counts.
        val usage = source("ui/settings/UsageScreen.kt")
        assertTrue(!usage.contains("call.model") && !usage.contains("Tokens per") && !usage.contains("Token mix"))
        assertTrue(usage.contains("Where credits went") && usage.contains("Request history"))
    }
}
