package com.piyushdoorwar.ahaarly.smoke

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.piyushdoorwar.ahaarly.ui.day.PastChatNote
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PastChatNoteSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun NC_14_the_note_and_its_button_fit_at_large_text_in_light_and_dark() {
        var scale by mutableFloatStateOf(1f)
        var dark by mutableStateOf(false)
        var opened = 0
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                AhaarlyTheme(darkTheme = dark) {
                    Box(Modifier.requiredWidth(320.dp)) { PastChatNote(LocalDate.of(2026, 12, 31), true, { opened++ }) }
                }
            }
        }
        val note = compose.onNodeWithText("Adding to Thu, 31 Dec")
        val button = compose.onNodeWithText("Go to today")
        for (text in listOf(1f, 2f)) for (theme in listOf(false, true)) {
            compose.runOnIdle { scale = text; dark = theme }
            note.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            button.assertIsDisplayed()
            val words = note.getUnclippedBoundsInRoot()
            val action = button.getUnclippedBoundsInRoot()
            assertTrue("apart at ${text}x", words.right <= action.left || words.bottom <= action.top)
            assertTrue("easy to tap at ${text}x", (action.bottom - action.top).value >= 47.5f)
        }
        button.performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }
}
