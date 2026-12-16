package com.piyushdoorwar.ahaarly.smoke

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.piyushdoorwar.ahaarly.MainActivity
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.data.db.DRINK_LOCAL
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import kotlinx.coroutines.runBlocking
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
    private fun openSettings() {
        clickIcon("Chat menu")
        clickIcon("Settings")
        waitText("Manage your app and connections")
    }

    @Test fun actualNavigationPersistsWaterFoodBackupAndClearsSession() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        assertNotNull(runBlocking { app.container.sessions.useSaved() })

        // LK-43/46: the shared flat drawer destination still opens Dashboard and returns to chat.
        clickIcon("Chat menu")
        waitText("Dashboard")
        compose.onAllNodesWithText("Dashboard", substring = false).onFirst().assertHasClickAction().performClick()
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
        waitText("Logged a drink")
        assertEquals(DRINK_LOCAL, runBlocking { app.container.database.drinkDao().all().single().status })

        clickIcon("My Foods")
        clickIcon("Add food")
        clickText("Enter food details manually")
        waitText("Save to My Foods")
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
        clickText("Sign out")
        waitText("Sign out of Ahaarly?")
        compose.onAllNodesWithText("Sign out", substring = false).onLast().performClick()
        waitText("Continue with Google")
        assertNull(runBlocking { app.container.sessions.useSaved() })
        assertEquals(1, runBlocking { app.container.database.drinkDao().loggedIds().size })
    }

    /** v0.15.0 field report: Food log, back arrow, then a quick tap on the chat menu button
     *  (where the Food log arrow was) landed on the leaving Food log page, popped the chat and
     *  left an empty screen. A pop is accepted only from the page on top of the back stack. */
    @Test fun NB_07_tap_on_leaving_food_log_arrow_cannot_pop_the_chat() {
        clickText("Continue with Google")
        waitText("Message Ahaarly")
        clickIcon("Food log")
        waitText("Nothing logged for this day.")
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.onAllNodesWithContentDescription("Back").onFirst().performClick()
            // Inside the exit transition: the Food log is still drawn over the chat header.
            compose.mainClock.advanceTimeBy(150)
            compose.onAllNodesWithContentDescription("Chat menu", useUnmergedTree = true).onFirst().performClick()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        waitText("Message Ahaarly")
        compose.onNodeWithContentDescription("Chat menu").assertIsDisplayed()
        compose.onAllNodesWithText("Nothing logged for this day.").assertCountEquals(0)

        // Tests share one process: leave it signed out, as the other flow expects.
        openSettings()
        clickText("Sign out")
        waitText("Sign out of Ahaarly?")
        compose.onAllNodesWithText("Sign out", substring = false).onLast().performClick()
        waitText("Continue with Google")
    }
}
