package com.piyushdoorwar.ahaarly.smoke

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.piyushdoorwar.ahaarly.MainActivity
import com.piyushdoorwar.ahaarly.ui.components.AppTabsTag
import com.piyushdoorwar.ahaarly.core.chat.WayIn
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.data.MainThreadCheck
import com.piyushdoorwar.ahaarly.data.db.DRINK_LOCAL
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** PL-26, RL-29: real MainActivity through production navigation and persistence. */
@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as SmokeApplication

    private fun waitText(text: String) {
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = false).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun clickText(text: String) {
        waitText(text)
        compose.onAllNodesWithText(text, substring = false).onFirst().performClick()
    }
    private fun clickIcon(label: String) {
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithContentDescription(label).onFirst().performClick()
    }
    /** NV-01: a bottom tab, told apart from the Food log / My Foods switch by its bar. */
    private fun clickTab(label: String) {
        val tab = hasText(label, substring = false) and hasClickAction() and hasAnyAncestor(hasTestTag(AppTabsTag))
        compose.waitUntil(20_000) { compose.onAllNodes(tab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(tab).performClick()
    }
    /** NV-06: Settings opens from the gear on the Profile tab. */
    private fun openSettings() {
        clickTab("Profile")
        clickIcon("Settings")
        waitText("Manage your app and connections")
    }

    /** PR-21 / ST-25a: Sign out moved to the Profile overview; deletion remains in Settings. */
    private fun signOutFromProfile() {
        compose.onAllNodesWithText("Sign out", substring = false).assertCountEquals(0)
        clickTab("Profile")
        waitText("Personal information")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Sign out", substring = false))
        // The tap sometimes reaches no node on the freshly returned overview (seen on small screens,
        // cause not found), so tap again while the dialog has not opened.
        val signOut = hasText("Sign out", substring = false) and hasClickAction() and isEnabled()
        val dialog = { compose.onAllNodesWithText("Sign out of Ahaarly?").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(20_000) { compose.onAllNodes(signOut).fetchSemanticsNodes().isNotEmpty() }
        for (attempt in 1..3) {
            compose.waitForIdle()
            compose.onNode(signOut).assertIsDisplayed().performClick()
            if (runCatching { compose.waitUntil(3_000) { dialog() } }.isSuccess) break
        }
        waitText("Sign out of Ahaarly?")
        compose.onAllNodesWithText("Sign out", substring = false).onLast().performClick()
        waitText("Continue with Google")
    }

    @Test fun actualNavigationPersistsWaterFoodBackupAndClearsSession() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        assertNotNull(runBlocking { app.container.sessions.useSaved() })

        // NV-01/NV-02: the Dashboard tab opens the dashboard, and Back returns to Chat.
        clickTab("Dashboard")
        waitText("Nutrition, hydration and activity")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitText("Message Ahaarly")

        compose.onNode(hasSetTextAction()).assertIsDisplayed().performTextInput("250 ml water")
        clickIcon("Send")
        // The proposal can render while the send action still owns the busy state.
        // Wait for the actual enabled review button, not just its visible label.
        val reviewButton = hasText("Review and save", substring = false) and hasClickAction() and isEnabled()
        compose.waitUntil(20_000) { compose.onAllNodes(reviewButton).fetchSemanticsNodes().isNotEmpty() }
        // The latest-card animation can move the target while the touch is dispatched.
        // Let Compose finish pending layout/scroll work, and require a displayed button.
        compose.waitForIdle()
        compose.onNode(reviewButton).assertIsDisplayed().assertIsEnabled().performClick()
        try {
            waitText("Review drinks")
        } catch (failure: AssertionError) {
            // Synthetic test account only. Preserve the exact failure and capture the UI state.
            throw AssertionError("Review sheet did not open. " + compose.onRoot(useUnmergedTree = true).printToString(), failure)
        }
        assertTrue(runBlocking { app.container.database.drinkDao().loggedIds().isEmpty() })
        clickText("Save")
        waitText("Added to hydration")
        assertEquals(DRINK_LOCAL, runBlocking { app.container.database.drinkDao().all().single().status })

        // NV-05: My Foods is the second option of the switch on the Food log tab.
        clickTab("Food log")
        waitText("Meals and totals for the day")
        clickText("My Foods")
        waitText("Find and manage your saved foods")
        // LK-100: + opens the Add food sheet; Enter manually opens the editor.
        clickIcon("Add food")
        clickText("Enter manually")
        waitText("Add food manually")
        fun field(label: String, text: String) {
            compose.onNode(hasSetTextAction() and hasText(label)).performScrollTo().performTextInput(text)
        }
        field("Food name", "Invented navigation food")
        field("Portion", "100")
        field("Unit", "g")
        NutrientCatalog.required.forEach { field("${it.label} (${it.unit.symbol})", "0") }
        compose.onNodeWithText("Save", substring = false).performClick()
        waitText("Invented navigation food")
        assertEquals("Invented navigation food", runBlocking { MyFoodRepository(app.container.database).snapshot().single().food.name })

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitText("Message Ahaarly")
        openSettings()
        clickText("Backup")
        // BK-25: export is a direct row now, not an action sheet.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Export backup file"))
        clickText("Export backup file")
        waitText("Backup exported.")
        assertTrue(app.exportedFile.readText().contains("Invented navigation food"))
        assertFalse(app.exportedFile.readText().contains("invented-smoke-session"))

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitText("Manage your app and connections")
        signOutFromProfile()
        assertNull(runBlocking { app.container.sessions.useSaved() })
        assertEquals(1, runBlocking { app.container.database.drinkDao().loggedIds().size })
    }

    /** NV-17: turning the phone moves the tabs by the window's width and keeps the page and the typed text. */
    @Test fun NV_17_turning_keeps_the_page_and_typed_text_and_moves_the_tabs() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        compose.onNode(hasSetTextAction()).performTextInput("invented half-typed lunch")
        clickTab("Dashboard")
        waitText("Nutrition, hydration and activity")
        val before = compose.activity
        fun turn(orientation: Int, landscape: Boolean) {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = orientation }
            compose.waitUntil(20_000) {
                val now = compose.activity.resources.configuration
                (now.screenWidthDp > now.screenHeightDp) == landscape
            }
            compose.waitForIdle()
        }
        fun tabsStandAtTheSide(): Boolean {
            val bounds = compose.onNodeWithTag(AppTabsTag).fetchSemanticsNode().boundsInRoot
            return bounds.height > bounds.width
        }
        assertEquals(compose.activity.resources.configuration.screenWidthDp >= 600, tabsStandAtTheSide())
        try {
            turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, landscape = true)
            waitText("Nutrition, hydration and activity")
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val width = root.width / compose.activity.resources.displayMetrics.density
            assertEquals(width >= 600, tabsStandAtTheSide())
            assertSame(before, compose.activity)
        } finally {
            turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, landscape = false)
        }
        clickTab("Chat")
        waitText("invented half-typed lunch")
        compose.onNode(hasSetTextAction()).performTextClearance()
        signOutFromProfile()
    }

    /** TS-06, MN-05: the strip opens the day's log and Back keeps the draft; a day opens from the chat menu. */
    @Test fun TS_06_MN_05_a_day_and_its_log_open_and_the_draft_stays() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        compose.onNode(hasSetTextAction()).performTextInput("invented half-typed dinner")
        val strip = hasContentDescription("Calories", substring = true) and hasClickAction()
        compose.waitUntil(20_000) { compose.onAllNodes(strip).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(strip).performClick()
        waitText("Meals and totals for the day")
        clickIcon("Back")
        waitText("invented half-typed dinner")
        compose.onNode(hasSetTextAction()).performTextClearance()
        // NV-05: from the day's log, the tab itself shows its own page, without Back.
        compose.onNode(strip).performClick()
        waitText("Meals and totals for the day")
        clickTab("Food log")
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isEmpty() }
        clickTab("Chat")
        waitText("Message Ahaarly")

        clickIcon("Menu")
        clickIcon("Open a day")
        clickText("OK")
        waitText("Message Ahaarly")
        compose.onAllNodesWithText("OK").assertCountEquals(0)
        signOutFromProfile()
    }

    /** SEC-18: a way in with a missing, wrong or extra detail opens the app as usual and does nothing else. */
    @Test fun SEC_18_unknown_actions_extras_and_links_are_ignored() {
        waitText("Continue with Google")
        val app = compose.activity.packageName
        listOf(
            Intent(),
            Intent("com.piyushdoorwar.ahaarly.action.NOT_A_THING"),
            Intent(Intent.ACTION_VIEW, "https://planted.example/redeem?code=INVENTED".toUri()),
            // DC-19 takes plain text only; that it waits for the chat has its own test below.
            Intent(Intent.ACTION_SEND).setType("text/html").putExtra(Intent.EXTRA_TEXT, "invented text"),
            Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, "not an address"),
            // DH-31: the water reminder's own tap, with details it never carries; signed out, it waits.
            Intent("com.piyushdoorwar.ahaarly.action.ADD_DRINK").putExtra("volume", "9999").putExtra("day", -1L),
        ).forEach { wayIn ->
            compose.activityRule.scenario.onActivity {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, wayIn.setPackage(app))
            }
            compose.waitForIdle()
            compose.onAllNodesWithText("Continue with Google").onFirst().assertIsDisplayed()
        }
        assertNull(runBlocking { this@NavigationSmokeTest.app.container.sessions.useSaved() })
    }

    /** NB-02: the arrow and the system back leave a page for the same place. */
    @Test fun NB_02_arrow_and_system_back_reach_the_same_page() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        openSettings()
        val settings = "Manage your app and connections"
        listOf<() -> Unit>({ clickIcon("Back") },
            { compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } }).forEach { back ->
            clickText("Backup")
            compose.waitUntil(20_000) { compose.onAllNodesWithText(settings).fetchSemanticsNodes().isEmpty() }
            compose.waitForIdle()
            back()
            waitText(settings)
        }
        signOutFromProfile()
    }

    /** v0.15.0 field report: a quick second tap where a leaving page's Back arrow was landed on
     *  the leaving page, popped the page under it and left an empty screen. A pop is accepted only
     *  from the page on top of the back stack (NB-07). With tabs, Settings over Profile keeps a
     *  Back arrow, so the same tap must leave Profile in place. */
    @Test fun NB_07_tap_on_leaving_settings_arrow_cannot_pop_profile() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        openSettings()
        compose.waitForIdle()
        val arrow = compose.onAllNodesWithContentDescription("Back").onFirst().fetchSemanticsNode().boundsInRoot.center
        compose.mainClock.autoAdvance = false
        try {
            compose.onAllNodesWithContentDescription("Back").onFirst().performClick()
            // Inside the exit transition: Settings is still drawn over the Profile header.
            compose.mainClock.advanceTimeBy(150)
            compose.onRoot().performTouchInput { click(arrow) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        clickIcon("Settings")
        waitText("Manage your app and connections")
        compose.onAllNodesWithText("Message Ahaarly").assertCountEquals(0)

        // Tests share one process: leave it signed out, as the other flow expects.
        signOutFromProfile()
    }

    /** DC-19, NV-18: a share comes through a second copy of the app, and a shortcut through its action. */
    @Test fun sharedTextAndAShortcutOpenTodaysChat() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        clickTab("Dashboard")
        app.startActivity(Intent(Intent.ACTION_SEND).setClass(app, MainActivity::class.java).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Invented barley bowl").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Invented barley bowl", substring = true).fetchSemanticsNodes().isNotEmpty() }
        app.startActivity(Intent(app, MainActivity::class.java).setAction(WayIn.ADD_WATER.action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        waitText("Add drink")
        clickText("Cancel")
        compose.onNode(hasText("Invented barley bowl", substring = true) and hasSetTextAction()).performTextClearance()
        signOutFromProfile()
    }

    /** QR-11: no file or network work of ours ran on the main thread while these flows ran. */
    @After fun nothingOfOursBlockedTheMainThread() =
        assertEquals(emptyList<String>(), MainThreadCheck.found.filterNot { " smoke." in it }) // The tests' own set-up doesn't count.
}
