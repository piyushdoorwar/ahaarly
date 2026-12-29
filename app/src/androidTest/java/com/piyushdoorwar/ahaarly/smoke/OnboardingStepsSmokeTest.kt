package com.piyushdoorwar.ahaarly.smoke

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.piyushdoorwar.ahaarly.core.auth.RemoteUserSummary
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingPermission
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress
import com.piyushdoorwar.ahaarly.core.onboarding.TermsGate
import com.piyushdoorwar.ahaarly.ui.onboarding.OnboardingTermsStep
import com.piyushdoorwar.ahaarly.ui.onboarding.OnboardingViewModel
import com.piyushdoorwar.ahaarly.ui.onboarding.PermissionsStep
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** PL-26: the guided setup's Permissions step, which the navigation smoke test skips. */
@RunWith(AndroidJUnit4::class)
class OnboardingStepsSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun LK_86_permissions_step_scrolls_at_large_text_with_its_action_pinned() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val account = SignedInAccount.from(RemoteUserSummary("00000000-0000-0000-0000-000000000001",
            "smoke@example.invalid", "Smoke User", googleSubjectHash = "0".repeat(64)))
        val vm = OnboardingViewModel(app)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                AhaarlyTheme {
                    Box(Modifier.requiredSize(360.dp, 640.dp)) {
                        PermissionsStep(OnboardingProgress().startingAfterTerms(), account, vm, null)
                    }
                }
            }
        }
        compose.onNodeWithText("Skip for now").assertIsDisplayed()
        compose.onNodeWithText(OnboardingPermission.MICROPHONE.title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Skip for now").assertIsDisplayed()
    }

    @Test fun ON_04_ticking_the_terms_moves_nothing_at_default_and_large_text() {
        var gate by mutableStateOf(TermsGate(read = true))
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                AhaarlyTheme {
                    Box(Modifier.requiredSize(360.dp, 800.dp)) {
                        OnboardingTermsStep(gate, {}, { gate = gate.copy(checked = it) }, {}, {}, {})
                    }
                }
            }
        }
        val label = "I am 18 or older and I agree to the Terms of Service and Privacy Policy"
        fun tops() = listOf(label, "Privacy Policy", "Agree and continue").map { compose.onNodeWithText(it).getUnclippedBoundsInRoot().top.value }
        for (text in listOf(1f, 2f)) {
            compose.runOnIdle { scale = text; gate = gate.copy(checked = false) }
            val before = tops()
            compose.onNodeWithText(label).performClick()
            compose.runOnIdle { assertTrue(gate.checked) }
            tops().zip(before) { now, was -> assertEquals("At ${text}x", was, now, 0.5f) }
        }
    }
}
