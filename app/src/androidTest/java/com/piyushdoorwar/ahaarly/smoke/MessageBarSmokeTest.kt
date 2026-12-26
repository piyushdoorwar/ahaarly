package com.piyushdoorwar.ahaarly.smoke

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.AppMessage
import com.piyushdoorwar.ahaarly.ui.components.EndsWait
import com.piyushdoorwar.ahaarly.ui.components.MessageHost
import com.piyushdoorwar.ahaarly.ui.components.Messages
import com.piyushdoorwar.ahaarly.ui.components.keepsMessageAbove
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UC-23, FL-19: the one message bar as drawn on Android. */
@RunWith(AndroidJUnit4::class)
class MessageBarSmokeTest {
    @get:Rule val rule = createComposeRule()
    private val messages = Messages()
    private val log = mutableListOf<String>()
    private var screen by mutableStateOf(true)
    private var sheet by mutableStateOf(false)

    private fun show() {
        rule.setContent {
            AhaarlyTheme {
                MessageHost(messages, Modifier.fillMaxSize()) {
                    if (screen) EndsWait("food_log")
                    Box(Modifier.align(Alignment.BottomCenter).testTag("composer").keepsMessageAbove().fillMaxWidth().height(90.dp))
                    if (sheet) ActionSheet({ sheet = false }) { Text("Sheet row") }
                }
            }
        }
        rule.runOnIdle {
            messages.show(AppMessage("Removed Invented dal", "Undo", "food_log", onEnd = { log += "end" }, onAction = { log += "undo" }))
        }
    }

    @Test fun uc23TheBarSitsAboveTheComposerAndUndoActsOnce() {
        show()
        val undo = rule.onNodeWithText("Undo").assertHeightIsAtLeast(48.dp)
        val gap = rule.onNodeWithTag("composer").getUnclippedBoundsInRoot().top - undo.getUnclippedBoundsInRoot().bottom
        assertTrue("8dp above the composer, was $gap", gap.value in 7f..9f)
        undo.performClick()
        rule.onNodeWithText("Removed Invented dal").assertDoesNotExist()
        assertEquals(listOf("undo"), log)
    }

    @Test fun fl19LeavingTheScreenEndsTheWait() {
        show()
        rule.runOnIdle { screen = false }
        rule.onNodeWithText("Undo").assertDoesNotExist()
        assertEquals(listOf("end"), log)
    }

    @Test fun uc23TheTimeEndsItAndASheetShowsItInside() {
        show()
        rule.runOnIdle { sheet = true }
        rule.waitForIdle()
        assertEquals("Once behind and once inside the sheet", 2, rule.onAllNodesWithText("Removed Invented dal").fetchSemanticsNodes().size)
        rule.waitUntil(9_000) { log.isNotEmpty() }
        assertEquals(listOf("end"), log)
    }
}
