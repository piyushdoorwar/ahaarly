package com.piyushdoorwar.ahaarly.smoke

import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.SemanticsActions
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.CaptureSheet
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.health.connect.client.records.NutritionRecord
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.db.*
import com.piyushdoorwar.ahaarly.data.images.CameraTarget
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import com.piyushdoorwar.ahaarly.ui.auth.SignInScreen
import com.piyushdoorwar.ahaarly.ui.day.*
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodEditor
import com.piyushdoorwar.ahaarly.ui.settings.BackupFileOptions
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** PL-26 component smoke tests: invented data, real Room and no external account or AI. */
@RunWith(AndroidJUnit4::class)
class UiSmokeTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AhaarlyDatabase
    private val preferences = MutableStateFlow(Settings(photoDays = 7))
    private val fake = NoExternalHealth()

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).build()
    }
    @After fun close() { db.close() }


    @Test fun LI_10_12_14_labels_are_accessible_and_opt_out_closes_sheet() {
        val enabled = mutableStateOf(true)
        val dark = mutableStateOf(false)
        val food = MyFood(name = "Invented label snack", barcode = "01234567890128",
            source = com.piyushdoorwar.ahaarly.core.model.MyFoodSource.LABEL_PHOTO,
            portion = 100.0, unit = "g", nutrients = mapOf("kcal" to 200.0, "sugar" to 30.0, "protein_g" to 12.0))
        compose.setContent {
            AhaarlyTheme(darkTheme = dark.value) {
                CompositionLocalProvider(com.piyushdoorwar.ahaarly.ui.components.LocalShowLabelInsights provides enabled.value) {
                    com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights(food)
                }
            }
        }
        compose.onNodeWithText("High in sugar", substring = false).assertIsDisplayed()
        compose.onNodeWithText("High in protein", substring = false).assertIsDisplayed()
        compose.runOnIdle { dark.value = true }
        compose.onNodeWithText("High in sugar", substring = false).assertIsDisplayed()
        compose.onNodeWithContentDescription("About these labels").assertHasClickAction()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Experimental", substring = false).assertIsDisplayed()
        compose.runOnIdle { enabled.value = false }
        compose.onNodeWithText("High in sugar", substring = false).assertDoesNotExist()
        compose.onNodeWithContentDescription("About these labels").assertDoesNotExist()
    }

    @Test fun LI_26_v2_catalog_badges_sheet_and_opt_out() {
        val enabled = mutableStateOf(true)
        val dark = mutableStateOf(false)
        val food = MyFood(name = "Invented catalog snack", barcode = "01234567890128",
            source = com.piyushdoorwar.ahaarly.core.model.MyFoodSource.LABEL_PHOTO,
            portion = 100.0, unit = "g", nutrients = mapOf("kcal" to 200.0, "sugar" to 30.0, "protein_g" to 12.0))
        val result = com.piyushdoorwar.ahaarly.core.insight.LabelInsightsV2.evaluate(
            com.piyushdoorwar.ahaarly.core.insight.InsightInput(
                com.piyushdoorwar.ahaarly.core.insight.InsightOrigin.CATALOG, "g", food.nutrients),
            com.piyushdoorwar.ahaarly.core.insight.InsightClassification.FOOD, true)!!
        compose.setContent {
            AhaarlyTheme(darkTheme = dark.value) {
                CompositionLocalProvider(com.piyushdoorwar.ahaarly.ui.components.LocalShowLabelInsights provides enabled.value) {
                    com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights(food, catalog = true, catalogInsights = result)
                }
            }
        }
        compose.onNodeWithText("High in sugar", substring = false).assertIsDisplayed()
        compose.onNodeWithText("High in protein", substring = false).assertIsDisplayed()
        compose.runOnIdle { dark.value = true }
        compose.onNodeWithText("High in protein", substring = false).assertIsDisplayed()
        compose.onNodeWithContentDescription("About these labels").assertHasClickAction()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Experimental", substring = false).assertIsDisplayed()
        compose.onNodeWithText("Nutrients of concern", substring = false).assertExists()
        compose.onNodeWithText("Nutritional strengths", substring = false).assertExists()
        compose.runOnIdle { enabled.value = false }
        compose.onNodeWithText("High in sugar", substring = false).assertDoesNotExist()
        compose.onNodeWithContentDescription("About these labels").assertDoesNotExist()
    }

    @Test fun LI_26_27_compact_warnings_wrap_at_narrow_width_and_large_text() {
        val enabled = mutableStateOf(true)
        val dark = mutableStateOf(false)
        val hit = com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryHit(
            barcode = "01234567890128", name = "Synthetic snack", version = 1, basis = "g",
            labelIds = listOf("high_sugar", "high_fat", "high_saturated_fat", "high_protein", "high_fibre"),
            incomplete = true)
        compose.setContent {
            AhaarlyTheme(darkTheme = dark.value) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1.5f),
                    com.piyushdoorwar.ahaarly.ui.components.LocalShowLabelInsights provides enabled.value
                ) {
                    androidx.compose.foundation.layout.Box(Modifier.width(280.dp).testTag("compact-insights-container")) {
                        Column {
                            com.piyushdoorwar.ahaarly.ui.components.CatalogCompactInsights(hit)
                        }
                    }
                }
            }
        }
        for (theme in listOf(false, true)) {
            compose.runOnIdle { dark.value = theme }
            val container = compose.onNodeWithTag("compact-insights-container").getUnclippedBoundsInRoot()
            for (label in listOf("High in sugar", "High in fat", "+1 more concerns", "+2 more strengths", "Some nutrition checks unavailable")) {
                val node = compose.onNodeWithText(label, substring = false).assertIsDisplayed()
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue("Badge must fit: $label ($bounds within $container)",
                    bounds.left >= container.left && bounds.right <= container.right)
            }
        }
        compose.runOnIdle { enabled.value = false }
        compose.onNodeWithText("High in sugar", substring = false).assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun LK_21_sheet_chain_escape_and_close_preserve_opener_and_draft() {
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                var stage by remember { mutableIntStateOf(0) }
                var draft by remember { mutableStateOf("Invented draft") }
                val opener = remember { FocusRequester() }
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(stage != 0)
                Column {
                    Text(draft)
                    TextButton(onClick = { owner.capture(opener); stage = 1 },
                        modifier = Modifier.focusRequester(opener)) { Text("Open actions") }
                }
                when (stage) {
                    1 -> ActionSheet(onDismiss = { stage = 0 }, title = "Actions") {
                        ActionSheetRow("Choose capture") { stage = 2 }
                    }
                    2 -> CaptureSheet("Capture", onClose = { stage = 0 }) {
                        TextButton(onClick = { draft = "Changed"; stage = 0 }) { Text("Confirm capture") }
                    }
                }
            }
        }
        // Explicitly establish the platform input mode. A Compose test key alone
        // is not proof that the emulator left touch mode. No production mode override.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val open = compose.onNodeWithText("Open actions")
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        fun awaitFocus(node: SemanticsNodeInteraction, stage: String) {
            try {
                compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
            } catch (error: ComposeTimeoutException) {
                throw AssertionError("Expected keyboard focus at $stage. " +
                    compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { it.config.toString() }, error)
            }
            node.assertIsFocused()
        }
        try {
            instrumentation.setInTouchMode(false)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            awaitFocus(open, "opener before opening")
            activate(open)
            compose.onNodeWithText("Actions").assertIsDisplayed()
            val close = compose.onNodeWithContentDescription("Close")
            awaitFocus(close, "action sheet close")
            activate(compose.onNodeWithText("Choose capture"))
            compose.onNodeWithText("Capture").assertIsDisplayed()
            awaitFocus(close, "capture sheet close")
            activate(close)
            compose.onNodeWithText("Capture").assertDoesNotExist()
            awaitFocus(open, "opener after capture close")
            compose.onNodeWithText("Invented draft").assertIsDisplayed()
            activate(open)
            awaitFocus(close, "action sheet reopened")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)
            compose.onNodeWithText("Actions").assertDoesNotExist()
            awaitFocus(open, "opener after Escape")
            compose.onNodeWithText("Invented draft").assertIsDisplayed()
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun LK_21_barcode_association_retry_preserves_input_and_returns_to_opener() {
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                var opened by remember { mutableStateOf(false) }
                val opener = remember { FocusRequester() }
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(opened)
                TextButton(onClick = { owner.capture(opener); opened = true },
                    modifier = Modifier.focusRequester(opener)) { Text("Attach fixture barcode") }
                if (opened) com.piyushdoorwar.ahaarly.ui.barcode.BarcodeAssociationSheet(
                    "Fixture food", onClose = { opened = false },
                    onConfirm = { _, done -> done(false) }, startScanning = false)
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Attach fixture barcode")
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        try {
            instrumentation.setInTouchMode(false)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            activate(opener)
            val entry = compose.onNodeWithText("Barcode number")
            entry.performTextInput("01234567890128")
            activate(compose.onNodeWithText("Confirm barcode"))
            compose.onNodeWithText("Couldn't attach this barcode.", substring = true).assertIsDisplayed()
            compose.onNodeWithText("01234567890128").assertIsDisplayed()
            activate(compose.onNodeWithText("Cancel"))
            compose.waitUntil(5_000) { runCatching { opener.assertIsFocused(); true }.getOrDefault(false) }
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun LK_21_backup_review_chain_returns_focus_to_restore_opener() {
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                var stage by remember { mutableIntStateOf(0) }
                val opener = remember { FocusRequester() }
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(stage != 0)
                TextButton(onClick = { owner.capture(opener); stage = 1 },
                    modifier = Modifier.focusRequester(opener)) { Text("Restore opener") }
                when (stage) {
                    1 -> androidx.compose.material3.AlertDialog(
                        onDismissRequest = { stage = 0 },
                        title = { Text("Restore points") },
                        text = { TextButton(onClick = { stage = 2 }) { Text("Inspect point") } },
                        confirmButton = { com.piyushdoorwar.ahaarly.ui.settings.BackupDialogCancel({ stage = 0 }, true) })
                    2 -> androidx.compose.material3.AlertDialog(
                        onDismissRequest = { stage = 0 },
                        title = { Text("Replace local data?") },
                        confirmButton = { TextButton(onClick = {}) { Text("Replace and restore") } },
                        dismissButton = { com.piyushdoorwar.ahaarly.ui.settings.BackupDialogCancel({ stage = 0 }, true) })
                }
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Restore opener")
        val cancel = compose.onNodeWithText("Cancel")
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        fun awaitFocus(node: SemanticsNodeInteraction) {
            compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
        }
        try {
            instrumentation.setInTouchMode(false)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(compose.onNodeWithText("Inspect point"))
            compose.onNodeWithText("Replace local data?").assertIsDisplayed()
            awaitFocus(cancel)
            activate(cancel)
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(cancel)
            awaitFocus(opener)
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun PR_14_LK_21_profile_discard_focus_retains_edits() {
        val back = FocusRequester()
        var discard by mutableStateOf(false)
        var left by mutableStateOf(false)
        var draft by mutableStateOf("Unsaved profile")
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(discard || left)
                if (!left) Column {
                    Text(draft)
                    TextButton(onClick = { owner.capture(back); discard = true },
                        modifier = Modifier.focusRequester(back)) { Text("Profile Back") }
                }
                if (discard) com.piyushdoorwar.ahaarly.ui.settings.ProfileDiscardDialog(
                    onKeepEditing = { discard = false },
                    onDiscard = { discard = false; draft = "Saved profile"; left = true },
                )
                if (left) Text("Profile closed")
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Profile Back", substring = false)
        val keep = compose.onNodeWithText("Keep editing", substring = false)
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        fun awaitFocus(node: SemanticsNodeInteraction) {
            compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
        }
        try {
            instrumentation.setInTouchMode(false)
            compose.runOnIdle { back.requestFocus() }
            awaitFocus(opener)
            activate(opener)
            awaitFocus(keep)
            activate(keep)
            awaitFocus(opener)
            compose.onNodeWithText("Unsaved profile").assertIsDisplayed()
            activate(opener)
            awaitFocus(keep)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            awaitFocus(opener)
            compose.onNodeWithText("Unsaved profile").assertIsDisplayed()
            activate(opener)
            awaitFocus(keep)
            activate(compose.onNodeWithText("Discard", substring = false))
            compose.onNodeWithText("Profile closed").assertIsDisplayed()
            compose.onNodeWithText("Unsaved profile").assertDoesNotExist()
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun PR_15_LK_21_profile_photo_chain_returns_focus_after_picker_and_write() {
        var stage by mutableIntStateOf(0)
        var busy by mutableStateOf(false)
        var hasPhoto by mutableStateOf(false)
        val requester = FocusRequester()
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(stage != 0 || busy)
                Column {
                    Text("Unsaved profile draft")
                    TextButton(onClick = { owner.capture(requester); stage = 1 },
                        enabled = !busy && stage != 3,
                        modifier = Modifier.focusRequester(requester)) { Text("Avatar edit") }
                    when (stage) {
                        1 -> com.piyushdoorwar.ahaarly.ui.settings.ProfilePhotoActions(
                            hasPhoto, busy, { stage = 0 }, { stage = 2 }, { busy = true; stage = 0 })
                        2 -> com.piyushdoorwar.ahaarly.ui.components.PhotoSelectionSheet(
                            onClose = { stage = 0 }, onChoose = { stage = 3 }, single = true)
                    }
                }
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Avatar edit")
        val close = compose.onNodeWithContentDescription("Close")
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        fun awaitFocus(node: SemanticsNodeInteraction) {
            compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
        }
        fun openChooser(label: String) {
            activate(opener)
            awaitFocus(close)
            activate(compose.onNodeWithText(label, substring = false))
            awaitFocus(close)
        }
        try {
            instrumentation.setInTouchMode(false)
            compose.runOnIdle { requester.requestFocus() }
            awaitFocus(opener)
            activate(opener)
            awaitFocus(close)
            activate(close)
            awaitFocus(opener)
            openChooser("Change photo")
            activate(close)
            awaitFocus(opener)
            openChooser("Change photo")
            activate(compose.onNodeWithText("Choose image", substring = false))
            opener.assertIsNotEnabled()
            // Activity result cancellation: no photo write.
            compose.runOnIdle { stage = 0 }
            awaitFocus(opener)
            openChooser("Change photo")
            activate(compose.onNodeWithText("Choose image", substring = false))
            // Successful activity result: restoration waits through the write.
            compose.runOnIdle { busy = true; stage = 0 }
            opener.assertIsNotEnabled()
            compose.runOnIdle { hasPhoto = true; busy = false }
            awaitFocus(opener)
            openChooser("Replace photo")
            activate(close)
            awaitFocus(opener)
            activate(opener)
            awaitFocus(close)
            activate(compose.onNodeWithText("Remove photo", substring = false))
            opener.assertIsNotEnabled()
            compose.runOnIdle { hasPhoto = false; busy = false }
            awaitFocus(opener)
            compose.onNodeWithText("Unsaved profile draft").assertIsDisplayed()
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun GA_06_LK_21_sign_out_cancel_restores_focus_without_signing_out() {
        var dialogOpen by mutableStateOf(false)
        var confirmed by mutableIntStateOf(0)
        val openerRequester = FocusRequester()
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(dialogOpen || confirmed > 0)
                if (confirmed == 0) {
                    TextButton(onClick = { owner.capture(openerRequester); dialogOpen = true },
                        modifier = Modifier.focusRequester(openerRequester)) { Text("Sign out") }
                } else {
                    Text("Signed out")
                }
                if (dialogOpen) com.piyushdoorwar.ahaarly.ui.settings.SignOutDialog(
                    onConfirm = { dialogOpen = false; confirmed++ },
                    onCancel = { dialogOpen = false },
                )
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Sign out", substring = false)
        val cancel = compose.onNodeWithText("Cancel", substring = false)
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        fun awaitFocus(node: SemanticsNodeInteraction) {
            compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
        }
        try {
            instrumentation.setInTouchMode(false)
            compose.runOnIdle { openerRequester.requestFocus() }
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(cancel)
            awaitFocus(opener)
            compose.runOnIdle { assertEquals(0, confirmed) }
            activate(opener)
            awaitFocus(cancel)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            awaitFocus(opener)
            compose.runOnIdle { assertEquals(0, confirmed) }
            activate(opener)
            awaitFocus(cancel)
            activate(compose.onAllNodesWithText("Sign out", substring = false)
                .filterToOne(hasAnyAncestor(isDialog())))
            compose.onNodeWithText("Signed out").assertIsDisplayed()
            compose.runOnIdle { assertEquals(1, confirmed) }
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun GA_L2a_LK_21_account_deletion_focus_recovers_after_failure() {
        var feedback by mutableStateOf(com.piyushdoorwar.ahaarly.ui.auth.DeletionRequestFeedback())
        val openerRequester = FocusRequester()
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(feedback.dialogOpen || feedback.busy)
                TextButton(onClick = { owner.capture(openerRequester); feedback = feedback.open() },
                    modifier = Modifier.focusRequester(openerRequester)) { Text("Request account deletion") }
                if (feedback.dialogOpen) com.piyushdoorwar.ahaarly.ui.settings.AccountDeletionDialog(
                    feedback, feedback.busy, { feedback = feedback.start(false) }, { feedback = feedback.dismiss() })
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Request account deletion", substring = false)
        val cancel = compose.onNodeWithText("Cancel", substring = false)
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        fun awaitFocus(node: SemanticsNodeInteraction) {
            compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
        }
        try {
            instrumentation.setInTouchMode(false)
            compose.runOnIdle { openerRequester.requestFocus() }
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(cancel)
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(compose.onNodeWithText("Request deletion", substring = false))
            cancel.assertIsNotEnabled()
            compose.onNodeWithText("Submitting request…", substring = false).assertIsDisplayed()
            compose.onNodeWithText("Submitting…", substring = false).assertIsNotEnabled()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.runOnIdle { assertTrue(feedback.dialogOpen); assertTrue(feedback.busy) }
            compose.runOnIdle { feedback = feedback.fail() }
            awaitFocus(cancel)
            activate(compose.onNodeWithText("Retry", substring = false))
            compose.onNodeWithText("Submitting request…", substring = false).assertIsDisplayed()
            cancel.assertIsNotEnabled()
            compose.runOnIdle { feedback = feedback.fail() }
            awaitFocus(cancel)
            activate(cancel)
            awaitFocus(opener)
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun LK_21_usage_clear_focus_recovers_after_failure_and_success() {
        val openerRequester = FocusRequester()
        var feedback by mutableStateOf(com.piyushdoorwar.ahaarly.ui.settings.UsageClearFeedback())
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val fallback = remember { FocusRequester() }
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(feedback.dialogOpen, preferFallback = feedback.cleared)
                Column {
                    // Keep the opener placed even after success to simulate a delayed DB flow.
                    TextButton(onClick = { owner.capture(openerRequester, fallback); feedback = feedback.open() },
                        modifier = Modifier.focusRequester(openerRequester)) { Text("Usage options") }
                    TextButton(onClick = {}, modifier = Modifier.focusRequester(fallback)) { Text("Selected period") }
                }
                if (feedback.dialogOpen) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { feedback = feedback.dismiss() },
                    title = { Text("Clear usage log?") },
                    text = { feedback.error?.let { Text(it) } },
                    confirmButton = { TextButton(onClick = { feedback = feedback.start() },
                        enabled = !feedback.busy) { Text("Clear") } },
                    dismissButton = { com.piyushdoorwar.ahaarly.ui.settings.UsageClearCancel(
                        { feedback = feedback.dismiss() }, !feedback.busy) })
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Usage options")
        val cancel = compose.onNodeWithText("Cancel")
        val clear = compose.onNodeWithText("Clear", substring = false)
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        fun awaitFocus(node: SemanticsNodeInteraction) {
            compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
        }
        try {
            instrumentation.setInTouchMode(false)
            // Establish the starting focus explicitly; a Tab can advance past an already focused opener.
            compose.runOnIdle { openerRequester.requestFocus() }
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(cancel)
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(clear)
            cancel.assertIsNotEnabled()
            compose.runOnIdle { feedback = feedback.fail() }
            awaitFocus(cancel)
            activate(cancel)
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            activate(clear)
            compose.runOnIdle { feedback = feedback.succeed() }
            awaitFocus(compose.onNodeWithText("Selected period"))
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @Test fun LK_21_rename_dialog_restores_focus_and_guards_pending_save() {
        var savedTitle by mutableStateOf("Original title")
        var visible by mutableStateOf(false)
        var state by mutableStateOf(RenameChatState(savedTitle))
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val opener = remember { FocusRequester() }
                val owner = rememberModalFocusOwner()
                owner.RestoreWhenClosed(visible)
                TextButton(onClick = {
                    owner.capture(opener)
                    state = RenameChatState(savedTitle)
                    visible = true
                }, modifier = Modifier.focusRequester(opener)) { Text("Open rename") }
                if (visible) RenameChatDialog(
                    state = state, onEdit = { state = state.edit(it) },
                    onSuggest = {}, onSave = { state = state.beginSave() },
                    onDismiss = { visible = false },
                )
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opener = compose.onNodeWithText("Open rename")
        val cancel = compose.onNodeWithText("Cancel")
        fun awaitFocus(node: SemanticsNodeInteraction) {
            compose.waitUntil(5_000) { runCatching { node.assertIsFocused(); true }.getOrDefault(false) }
            node.assertIsFocused()
        }
        fun activate(node: SemanticsNodeInteraction) =
            node.performSemanticsAction(SemanticsActions.OnClick) { it.invoke() }
        try {
            instrumentation.setInTouchMode(false)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            awaitFocus(opener)
            activate(opener)
            awaitFocus(cancel)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)
            compose.onNodeWithText("Rename chat").assertDoesNotExist()
            awaitFocus(opener)
            assertEquals("Original title", savedTitle)

            activate(opener)
            awaitFocus(cancel)
            compose.runOnIdle { state = state.edit("Edited title") }
            activate(compose.onNodeWithText("Save"))
            cancel.assertIsNotEnabled()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)
            compose.onNodeWithText("Rename chat").assertIsDisplayed()
            compose.runOnIdle { state = state.saveFailed("Couldn't save the title. Try again.") }
            compose.onNodeWithText("Edited title").assertIsDisplayed()
            cancel.assertIsEnabled()
            activate(cancel)
            awaitFocus(opener)
            assertEquals("Original title", savedTitle)
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    @Test fun LK_22_attachment_remove_target_overlays_photo_without_opening_it() {
        var opens = 0
        var removals = 0
        val file = File(context.cacheDir, "invented-preview-photo.jpg")
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                // The test root imposes tight screen-size constraints; the composer's real parent
                // (a Row) is loose, so relax them or the 68 dp box would stretch to the screen.
                Box(Modifier.wrapContentSize(Alignment.TopStart)) {
                    ComposerPhotoActions(file, 1, true, onOpen = { opens++ }, onRemove = { removals++ })
                }
            }
        }
        val open = compose.onNodeWithContentDescription("Open photo 1")
        val remove = compose.onNodeWithContentDescription("Remove photo 1")
        open.assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(68.dp)
        remove.assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val photoBounds = open.getUnclippedBoundsInRoot()
        val removeBounds = remove.getUnclippedBoundsInRoot()
        assertEquals(photoBounds.top, removeBounds.top)
        assertEquals(photoBounds.right, removeBounds.right)
        assertTrue(removeBounds.bottom < photoBounds.bottom)
        // The 48 dp remove target covers the thumbnail's centre by design (DC-09), so tap the
        // unobscured bottom-left corner; performClick() would hit the remove target instead.
        open.performTouchInput { click(bottomLeft + Offset(8.dp.toPx(), -8.dp.toPx())) }
        assertEquals(1, opens)
        assertEquals(0, removals)
        remove.performClick()
        assertEquals(1, opens)
        assertEquals(1, removals)
    }

    @Test fun LK_22_meal_action_and_saved_food_rows_at_large_text() {
        var logged = 0
        var picked = 0
        val name = "Lunch with a long planned meal title"
        val food = "A long saved food name with a detailed description"
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, 1.5f)) {
                    Column(Modifier.width(240.dp)) {
                        MealPlanActionRow("460 kcal · 24 g protein", name, MealPlanActionFeedback.AVAILABLE) { logged++ }
                        SavedFoodPickerRow(food) { picked++ }
                    }
                }
            }
        }
        val action = compose.onNodeWithContentDescription("Log this: $name")
        val picker = compose.onNodeWithText(food)
        action.assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        picker.assertHasClickAction().assertWidthIsAtLeast(240.dp).assertHeightIsAtLeast(48.dp)
        val summary = compose.onNodeWithText("460 kcal · 24 g protein")
        assertTrue(summary.getUnclippedBoundsInRoot().bottom <= action.getUnclippedBoundsInRoot().top)
        assertTrue(action.getUnclippedBoundsInRoot().bottom <= picker.getUnclippedBoundsInRoot().top)
        action.performClick()
        assertEquals(1, logged)
        assertEquals(0, picked)
        picker.performClick()
        assertEquals(1, picked)
        assertEquals(1, logged)
    }

    @Test fun LK_40_43_51_shared_rows_wrap_and_header_actions_keep_independent_targets() {
        var opened = 0
        var first = 0
        var second = 0
        val title = "Connection management"
        val detail = "Review the current connection and manage its settings"
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, 1.5f)) {
                    Column(Modifier.width(300.dp)) {
                        com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow(
                            title, { opened++ }, detail,
                            icon = com.piyushdoorwar.ahaarly.ui.theme.AppIcons.next)
                        com.piyushdoorwar.ahaarly.ui.components.DialogHeader("Review", {}) {
                            com.piyushdoorwar.ahaarly.ui.components.HeaderIcon(
                                com.piyushdoorwar.ahaarly.ui.theme.AppIcons.edit, "First action") { first++ }
                            com.piyushdoorwar.ahaarly.ui.components.HeaderIcon(
                                com.piyushdoorwar.ahaarly.ui.theme.AppIcons.next, "Second action") { second++ }
                        }
                    }
                }
            }
        }
        val row = compose.onNodeWithText(title)
        row.assertHasClickAction().assertHeightIsAtLeast(56.dp)
        val titleBounds = compose.onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val detailBounds = compose.onNodeWithText(detail, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(detailBounds.top >= titleBounds.bottom)
        assertTrue(detailBounds.top - titleBounds.bottom <= 4.dp)
        val a = compose.onNodeWithContentDescription("First action")
        val b = compose.onNodeWithContentDescription("Second action")
        a.assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        b.assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        assertTrue(b.getUnclippedBoundsInRoot().left - a.getUnclippedBoundsInRoot().right >= 8.dp)
        row.performClick()
        a.performClick()
        b.performClick()
        assertEquals(1, opened)
        assertEquals(1, first)
        assertEquals(1, second)
    }

    @Test fun LK_22_date_navigation_targets_and_disabled_future_day() {
        val today = java.time.LocalDate.parse("2026-12-12")
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                var selected by remember { mutableStateOf(today) }
                FoodDatePicker(selected, today, true) { selected = it }
            }
        }
        val previous = compose.onNodeWithContentDescription("Previous day")
        val next = compose.onNodeWithContentDescription("Next day")
        previous.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        next.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).assertIsNotEnabled()
        previous.performClick()
        compose.onNodeWithText("Yesterday").assertIsDisplayed()
        next.assertIsEnabled().performClick()
        compose.onNodeWithText("Today").assertIsDisplayed()
        next.assertIsNotEnabled()
    }

    @Test fun signInAndQuickWaterReview() {
        val now = ZonedDateTime.now(ZoneOffset.UTC).minusMinutes(1)
        val day = com.piyushdoorwar.ahaarly.core.time.DayBoundary.dayOf(now.toInstant(), now.zone)
        val repository = DayChatRepository(db, PhotoStore(context), ClaudeService(
            loadTool = { error("Unexpected Claude tool") }, connect = { error("Unexpected Claude connection") }),
            HealthConnectGateway(context))
        val drinks = DrinkRepository(db, fake, preferences)
        val sync = EntrySyncRepository(db.dayDao(), fake, preferences, drinks)
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                var signedIn by remember { mutableStateOf(false) }
                var draft by remember { mutableStateOf(ChatDraft()) }
                var proposed by remember { mutableStateOf(emptyList<DrinkEntry>()) }
                var reviewing by remember { mutableStateOf(false) }
                var saved by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                if (!signedIn) {
                    SignInScreen(false, null, onContinueWithGoogle = { signedIn = true }, onOpenPrivacy = {}, onOpenTerms = {})
                } else Column {
                    val actions = object : DraftActions {
                        override fun type(text: String) { draft = draft.copy(text = text) }
                        override fun appendDictation(draftId: String, transcript: String) = error("Not used")
                        override fun removePhoto(file: File) = error("Not used")
                        override fun prepareCamera(): CameraTarget? = error("Not used")
                        override fun deleteCameraTarget(uri: Uri) = error("Not used")
                        override fun showError(message: String) = error(message)
                        override fun attach(draftId: String, uris: List<Uri>, camera: Boolean) = error("Not used")
                        override fun stopReply() = error("Not used")
                        override fun sendWithoutPhoto() = Unit
                        override fun send() {
                            scope.launch {
                                val read = repository.quickRead(draft.text, preferences.value, day, now)
                                check(read.complete)
                                repository.saveLocalTurn("smoke-chat", day, draft.text, read, preferences.value, now)
                                proposed = db.drinkDao().all()
                                draft = ChatDraft()
                            }
                        }
                    }
                    ChatComposer(draft, true, actions, "smoke-chat")
                    if (proposed.isNotEmpty() && !saved) {
                        ProposalCard(emptyList(), true, {}, { reviewing = true }, {}, drinks = proposed, readWithoutAi = true)
                    }
                    if (saved) Text("Saved")
                    if (reviewing) ReviewSheet(emptyList(), { reviewing = false }, {}, {
                        scope.launch {
                            check(sync.approve(emptyList(), proposed, now.zone, { false }))
                            reviewing = false
                            saved = true
                        }
                    }, true, drinks = proposed, readWithoutAi = true)
                }
            }
        }
        compose.onNodeWithText("By continuing you confirm you are 18 or older and agree to the Terms of Service").assertIsDisplayed()
        compose.onNodeWithText("Terms of Service", substring = false).assertIsDisplayed()
        compose.onNodeWithText("Privacy Policy", substring = false).assertIsDisplayed()
        compose.onNodeWithText("Continue with Google").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("250 ml water")
        compose.onNodeWithContentDescription("Send").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Review and save").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(runBlocking { db.drinkDao().loggedIds().isEmpty() })
        compose.onNodeWithText("Review and save").performClick()
        compose.onNodeWithText("Review drinks").assertIsDisplayed()
        compose.onNodeWithText("Save", substring = false).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Saved", substring = false).fetchSemanticsNodes().isNotEmpty() }
        val saved = runBlocking { db.drinkDao().all().single() }
        assertEquals(DRINK_LOCAL, saved.status)
        assertEquals(250.0, saved.volumeMl, 0.0)
    }

    @Test fun FU_08_attached_entry_shows_its_name_in_the_composer_and_in_the_sent_message() {
        val id = "01a2d28a-a58e-71a7-a9be-586a1c13da30"
        var draft by mutableStateOf(ChatDraft(change = com.piyushdoorwar.ahaarly.core.chat.ChangeReply(listOf(id), listOf("Invented mysore pak"))))
        var logged by mutableStateOf(mapOf(id to "Invented mysore pak"))
        val actions = object : DraftActions {
            override fun type(text: String) { draft = draft.copy(text = text) }
            override fun removeChange() { draft = draft.copy(change = null) }
            override fun appendDictation(draftId: String, transcript: String) = error("Not used")
            override fun removePhoto(file: File) = error("Not used")
            override fun prepareCamera(): CameraTarget? = error("Not used")
            override fun deleteCameraTarget(uri: Uri) = error("Not used")
            override fun showError(message: String) = error(message)
            override fun attach(draftId: String, uris: List<Uri>, camera: Boolean) = error("Not used")
            override fun stopReply() = error("Not used")
            override fun sendWithoutPhoto() = Unit
            override fun send() = Unit
        }
        val sent = com.piyushdoorwar.ahaarly.data.db.ChatMessage("sent", "2026-12-10", "user",
            "Change the Invented tea: make it 2\n\nSelected entry reference(s): $id", api_content = "[]", created_at = 1)
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                Column {
                    com.piyushdoorwar.ahaarly.ui.day.MessageBubble(sent, 7, { File(it) })
                    ChatComposer(draft, true, actions, "attached",
                        change = com.piyushdoorwar.ahaarly.ui.day.ComposerChange.of(draft.change, logged))
                }
            }
        }
        compose.onNodeWithContentDescription("Change to Invented tea", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("make it 2").assertIsDisplayed()
        compose.onAllNodesWithText(id, substring = true).assertCountEquals(0)
        compose.onNodeWithContentDescription("Changing Invented mysore pak").assertIsDisplayed()
        compose.onNodeWithText("What should change?").assertIsDisplayed()
        compose.onNodeWithContentDescription("Send").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("make it 3")
        compose.onNodeWithContentDescription("Send").assertIsEnabled()
        logged = emptyMap()
        compose.onNodeWithText("Invented mysore pak is no longer in your log. Remove it to send this as a new message.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Remove Invented mysore pak from this message").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithContentDescription("Send").assertIsEnabled()
        compose.onNodeWithText("make it 3").assertIsDisplayed()
    }

    @Test fun UC_03_deletion_reference_has_a_copy_button_that_reports_only_after_writing() {
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                SignInScreen(false, null, onContinueWithGoogle = {}, onOpenPrivacy = {}, onOpenTerms = {},
                    deletion = com.piyushdoorwar.ahaarly.core.auth.DeletionNotice(
                        error = "deletion_pending", reference = "DEL-INVENTED-0001", requestedAt = "2026-01-02T00:00:00Z"))
            }
        }
        compose.onNodeWithText("Reference: DEL-INVENTED-0001").assertIsDisplayed()
        compose.onNodeWithText("Copy reference").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Copied").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Couldn't copy. Select the reference to copy it.").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun addMyFood() {
        val repo = MyFoodRepository(db)
        val initial = MyFood(portion = 100.0, unit = "g", nutrients = NutrientCatalog.required.associate { it.key to 0.0 })
        compose.setContent {
            AhaarlyTheme(darkTheme = false) {
                var saved by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                if (!saved) MyFoodEditor(initial, {}, { food ->
                    scope.launch { repo.save(food); saved = true }
                }) else Text("Food saved")
            }
        }
        compose.onNodeWithText("Food name").performTextInput("Invented snack")
        compose.onNodeWithText("Save", substring = false).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Food saved").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Invented snack", runBlocking { repo.snapshot().single().food.name })
    }

    /** QR-04: Android ends the app with a half-typed food; it comes back typed. */
    @Test fun halfTypedFoodSurvives() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        val initial = MyFood(portion = 100.0, unit = "g", nutrients = NutrientCatalog.required.associate { it.key to 0.0 })
        restoration.setContent { AhaarlyTheme(darkTheme = false) { MyFoodEditor(initial, {}, {}) } }
        compose.onNodeWithText("Food name").performTextInput("Invented half snack")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Invented half snack").assertIsDisplayed()
    }

    @Test fun exportBackup() {
        val repo = MyFoodRepository(db)
        runBlocking { repo.save(MyFood(name = "Invented backup food", portion = 100.0, unit = "g",
            nutrients = NutrientCatalog.required.associate { it.key to 0.0 })) }
        val backup = BackupRepository(context, db, SettingsStore(context), PhotoStore(context))
        val file = File.createTempFile("smoke-backup-", ".json", context.cacheDir)
        try {
            compose.setContent {
                AhaarlyTheme(darkTheme = false) {
                    var exported by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    if (!exported) BackupFileOptions(true, {}, onExport = {
                        scope.launch { backup.export(file); exported = true }
                    }, onImport = {})
                    else Text("Exported")
                }
            }
            compose.onNodeWithText("Export backup").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Exported").fetchSemanticsNodes().isNotEmpty() }
            assertTrue(file.length() > 0)
            assertTrue(file.readText().contains("Invented backup food"))
            val preview = runBlocking { backup.inspect(file) }
            runBlocking { backup.discard(preview) }
        } finally { file.delete() }
    }

    private class NoExternalHealth : HealthSyncGateway {
        override val writePermission = "nutrition-write"
        override val readPermission = "nutrition-read"
        override val hydrationWritePermission = "hydration-write"
        override val ownPackageName = "com.example.smoke"
        override fun availability() = HealthConnectGateway.Availability.UNAVAILABLE
        override suspend fun grantedPermissions() = emptySet<String>()
        override suspend fun hasWritePermission() = false
        override suspend fun write(items: List<FoodItem>): List<String> = error("Unexpected Health Connect write")
        override suspend fun delete(clientId: String): Unit = error("Unexpected Health Connect delete")
        override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> = error("Unexpected Health Connect read")
        override suspend fun writeDrink(drink: DrinkEntry): Unit = error("Unexpected hydration write")
        override suspend fun deleteDrink(id: String): Unit = error("Unexpected hydration delete")
    }
}
