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
        compose.onNode(hasSetTextAction()).assertIsDisplayed().performTextInput("250 ml water")
        clickIcon("Send")
        clickText("Review and save")
        waitText("Review drinks")
        assertTrue(runBlocking { app.container.database.drinkDao().loggedIds().isEmpty() })
        clickText("Save")
        waitText("Logged a drink")
        assertEquals(DRINK_LOCAL, runBlocking { app.container.database.drinkDao().all().single().status })

        clickIcon("My Foods")
        clickIcon("Add food")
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
        clickText("Export or import")
        clickText("Export backup")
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
}
