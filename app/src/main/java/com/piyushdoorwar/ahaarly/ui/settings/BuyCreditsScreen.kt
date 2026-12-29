package com.piyushdoorwar.ahaarly.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.piyushdoorwar.ahaarly.core.billing.PackRow
import com.piyushdoorwar.ahaarly.core.billing.PlayBillingText
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.SaveTick
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import com.piyushdoorwar.ahaarly.ui.components.rememberCommitHaptics
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** BL-12: "How credits work" opens the Terms at clause 15. */
internal const val CREDITS_TERMS_URL = "https://ahaarly.com/terms/#price"

/** BL-19: runs [onResume] each time the page comes to the foreground. */
@Composable
internal fun OnPageResumed(onResume: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { onResume() }
    }
}

/**
 * BL-12..BL-23: the Buy credits subpage (Play build only, BL-11). Prices come only from Google
 * Play; a tapped row opens Google Play's purchase sheet after any Terms acceptance; the result shows
 * in that row.
 */
@Composable
internal fun BuyCreditsScreen(
    settings: SettingsViewModel,
    vm: BuyCreditsViewModel,
    onBack: () -> Unit,
    onOpenTerms: (String) -> Unit,
    onRedeemVoucher: () -> Unit,
    onGranted: () -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val credits by settings.credits.collectAsStateWithLifecycle()
    val summary = credits.summary
    val colors = LocalAhaarlyColors.current
    val activity = LocalContext.current.findActivity()
    var termsChecked by rememberSaveable { mutableStateOf(false) }
    val needsTerms = summary != null && !summary.termsAccepted
    val rowsEnabled = !state.locked && (!needsTerms || termsChecked)

    LaunchedEffect(Unit) { vm.open(settings::refreshCreditsForPurchase) }
    LaunchedEffect(summary) { vm.summaryChanged(summary) }
    LaunchedEffect(state.termsReset) { if (state.termsReset > 0) termsChecked = false }
    OnPageResumed(settings::syncPlayPurchases)
    // BL-15, NB-06: back stays here while a purchase runs, and says why.
    val back = com.piyushdoorwar.ahaarly.ui.components.busyAwareBack(state.locked, com.piyushdoorwar.ahaarly.ui.components.WAIT_FOR_PURCHASE, onBack)

    // LK-80: a grant confirms with the haptic and a drawn check.
    val haptics = rememberCommitHaptics()
    val tick = remember { androidx.compose.animation.core.Animatable(1f) }
    val motion = appMotionEnabled()
    val receipt = state.status as? RowStatus.Receipt
    LaunchedEffect(receipt) {
        if (receipt == null) return@LaunchedEffect
        haptics.confirm()
        onGranted()
        if (motion) {
            tick.snapTo(0f)
            tick.animateTo(1f, AhaarlyMotion.inPlace(AhaarlyMotion.SHEET))
        }
    }

    val buy: (PackRow) -> Unit = { row ->
        if (activity != null) vm.buy(activity, row,
            acceptTermsVersion = if (needsTerms) summary?.currentTermsVersion else null,
            onTermsAccepted = settings::markCreditsTermsAccepted)
    }
    val focus = remember { mutableMapOf<String, FocusRequester>() }
    // LK-21, BL-23: focus returns to the tapped row after Google Play's sheet closes.
    LaunchedEffect(state.focusRequest) {
        val id = state.focusProductId ?: return@LaunchedEffect
        runCatching { focus[id]?.requestFocus() }
    }

    // SEC-16: the guard belongs to the page, not to a row that can scroll away.
    val covered = com.piyushdoorwar.ahaarly.ui.components.rememberCoveredTapGuard()
    SettingsPage(
        title = PlayBillingText.PAGE_TITLE,
        onBack = back,
        fixed = if (covered) ({ com.piyushdoorwar.ahaarly.ui.components.CoveredTapText(true) }) else null,
        groupSpacing = AhaarlySpacing.xl,
    ) {
        item {
            Text(PlayBillingText.PAID_THROUGH, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (needsTerms) {
            item {
                BuyTermsPanel(
                    checked = termsChecked,
                    enabled = !state.locked,
                    onChecked = {
                        termsChecked = it
                        vm.clearTermsError()
                    },
                    onRead = { onOpenTerms("https://ahaarly.com/terms/") },
                )
            }
            if (!termsChecked) item {
                Text(PlayBillingText.TERMS_REASON, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        state.termsError?.let { error ->
            item {
                Text(error, color = colors.warning, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        item {
            when (state.phase) {
                BuyPagePhase.LOADING_SUMMARY -> ProgressLine("Loading credits…")
                BuyPagePhase.LOADING_PRICES -> ProgressLine(PlayBillingText.LOADING_PRICES)
                BuyPagePhase.PRICES_TIMED_OUT ->
                    PageMessage(PlayBillingText.PRICES_TIMED_OUT, PlayBillingText.TRY_AGAIN) { vm.open(settings::refreshCreditsForPurchase) }
                BuyPagePhase.SUMMARY_FAILED ->
                    PageMessage(PlayBillingText.SUMMARY_FAILED, PlayBillingText.TRY_AGAIN) { vm.open(settings::refreshCreditsForPurchase) }
                BuyPagePhase.NOT_OFFERED -> Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                    StatusText(PlayBillingText.NOT_OFFERED)
                    PrimaryButton(onClick = onRedeemVoucher, modifier = Modifier.fillMaxWidth()) {
                        Text(PlayBillingText.REDEEM_VOUCHER)
                    }
                }
                BuyPagePhase.PLAY_UNAVAILABLE ->
                    PageMessage(PlayBillingText.PLAY_UNAVAILABLE, PlayBillingText.TRY_AGAIN) { vm.open(settings::refreshCreditsForPurchase) }
                BuyPagePhase.NO_ROWS -> StatusText(PlayBillingText.NO_PACKS)
                BuyPagePhase.ROWS -> SettingsStatusCard {
                    state.rows.forEachIndexed { index, row ->
                        if (index > 0) com.piyushdoorwar.ahaarly.ui.components.BetweenRowsDivider(index)
                        val requester = remember(row.productId) { focus.getOrPut(row.productId) { FocusRequester() } }
                        PackRowItem(
                            row = row,
                            enabled = rowsEnabled,
                            status = state.status?.takeIf { it.productId == row.productId },
                            tick = tick.value,
                            modifier = Modifier.focusRequester(requester),
                            onBuy = { buy(row) },
                            onAction = { action ->
                                when (action) {
                                    RowAction.CHECK_NOW -> vm.checkNow(row.productId)
                                    RowAction.TRY_AGAIN -> if (activity != null) vm.tryAgain(activity, row,
                                        acceptTermsVersion = if (needsTerms) summary?.currentTermsVersion else null,
                                        onTermsAccepted = settings::markCreditsTermsAccepted)
                                }
                            },
                            actionsEnabled = !state.locked && (!needsTerms || termsChecked),
                        )
                    }
                }
            }
        }
        item {
            TextButton(onClick = { onOpenTerms(CREDITS_TERMS_URL) }, enabled = !state.locked,
                modifier = Modifier.heightIn(min = 48.dp)) {
                Text(PlayBillingText.HOW_CREDITS_WORK)
            }
        }
    }
}

/** HA-70b, BL-14: the same Terms panel as the voucher page. */
@Composable
private fun BuyTermsPanel(checked: Boolean, enabled: Boolean, onChecked: (Boolean) -> Unit, onRead: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    SettingsSection("Updated Terms of Service", separated = false) {
        Column(
            Modifier.fillMaxWidth().background(colors.surfaceRaised, MaterialTheme.shapes.large).padding(AhaarlySpacing.l),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                    value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChecked,
                ),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
            ) {
                Box(Modifier.padding(top = AhaarlySpacing.m).size(24.dp), contentAlignment = Alignment.Center) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                }
                Text(
                    "I agree to the updated Terms of Service",
                    modifier = Modifier.weight(1f).padding(vertical = AhaarlySpacing.m),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = onRead, enabled = enabled, modifier = Modifier.padding(start = 24.dp)) {
                Text("Read the updated Terms of Service")
            }
        }
    }
}

/**
 * BL-12, BL-23: one pack. The whole row is one button of at least 48dp; at large text the price
 * moves under the title and validity instead of being cut. The tapped row's state shows under it.
 */
@Composable
private fun PackRowItem(
    row: PackRow,
    enabled: Boolean,
    status: RowStatus?,
    tick: Float,
    modifier: Modifier,
    onBuy: () -> Unit,
    onAction: (RowAction) -> Unit,
    actionsEnabled: Boolean,
) {
    val colors = LocalAhaarlyColors.current
    val stacked = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    val tint = if (enabled) colors.ink else colors.muted
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        val target = modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onBuy)
            .clearAndSetSemantics {
                contentDescription = row.accessibilityLabel
                role = Role.Button
                if (enabled) onClick { onBuy(); true } else disabled()
            }
        val details: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                Text(row.title, color = tint, style = MaterialTheme.typography.bodyLarge)
                Text(row.validityLine, color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (stacked) {
            Column(target.padding(vertical = AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                details()
                Text(row.formattedPrice, color = tint, style = MaterialTheme.typography.titleMedium)
            }
        } else {
            Row(target.padding(vertical = AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                Box(Modifier.weight(1f)) { details() }
                Text(row.formattedPrice, color = tint, style = MaterialTheme.typography.titleMedium)
            }
        }
        when (status) {
            null -> Unit
            is RowStatus.Progress -> ProgressLine(status.text)
            is RowStatus.Receipt -> Row(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SaveTick(tick, colors.accent)
                Text(status.text, color = colors.ink, style = MaterialTheme.typography.bodyMedium)
            }
            is RowStatus.Message -> Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                StatusText(status.text)
                status.action?.let { action ->
                    TextButton(onClick = { onAction(action) }, enabled = actionsEnabled, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (action == RowAction.CHECK_NOW) PlayBillingText.CHECK_NOW else PlayBillingText.TRY_AGAIN)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressLine(text: String) {
    val colors = LocalAhaarlyColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActivityProgress(Modifier.size(18.dp))
        Text(text, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StatusText(text: String) {
    Text(text, color = LocalAhaarlyColors.current.ink, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun PageMessage(text: String, action: String, onAction: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        StatusText(text)
        TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(action) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** BL-23: from this text scale the price moves under the title (200% always does). */
private const val LARGE_TEXT_SCALE = 1.5f
