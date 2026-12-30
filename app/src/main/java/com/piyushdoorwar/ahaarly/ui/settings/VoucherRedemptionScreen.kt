package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.UnlearnedInput
import com.piyushdoorwar.ahaarly.ui.components.shakeOn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.credits.VoucherRedemptionReceipt
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun VoucherRedemptionScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
    onOpenTerms: () -> Unit,
) {
    val credits by vm.credits.collectAsStateWithLifecycle()
    val redemption by vm.voucherRedemption.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val termsCheckedState = remember { mutableStateOf(false) }
    val termsChecked by termsCheckedState
    val code = redemption.code
    val waiting = redemption.voucher
    val summary = credits.summary
    val needsTerms = summary != null && !summary.termsAccepted
    val pending = redemption.submitting
    val redemptionError = redemption.error

    LaunchedEffect(Unit) {
        vm.refreshCredits(force = true)
    }
    LaunchedEffect(redemption.termsVersionConflict) {
        if (redemption.termsVersionConflict) termsCheckedState.value = false
    }
    val back = com.piyushdoorwar.ahaarly.ui.components.busyAwareBack(pending, com.piyushdoorwar.ahaarly.ui.components.WAIT_FOR_VOUCHER, onBack)
    // LK-80: a redeemed voucher confirms with the haptic and a drawn check; the first one on this
    // phone also plays the small celebration. A refused code shakes the field with the reject haptic.
    val haptics = com.piyushdoorwar.ahaarly.ui.components.rememberCommitHaptics()
    val moments = com.piyushdoorwar.ahaarly.ui.components.rememberFirstMoments()
    var celebrate by remember { mutableStateOf(false) }
    val tick = remember { androidx.compose.animation.core.Animatable(1f) }
    val motion = com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled()
    LaunchedEffect(redemption.receipt) {
        if (redemption.receipt == null) return@LaunchedEffect
        haptics.confirm()
        celebrate = moments.claim("first_voucher_redemption")
        if (motion) {
            tick.snapTo(0f)
            tick.animateTo(1f, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SHEET))
        }
    }
    LaunchedEffect(redemptionError) { if (redemptionError != null) haptics.reject() }

    // SEC-16: the guard belongs to the page, not to a row that can scroll away.
    val covered = com.piyushdoorwar.ahaarly.ui.components.rememberCoveredTapGuard()
    SettingsPage(
        title = "Redeem voucher",
        onBack = back,
        fixed = if (covered) ({ com.piyushdoorwar.ahaarly.ui.components.CoveredTapText(true) }) else null,
        footer = {
            PrimaryButton(
                onClick = {
                    if (redemption.receipt != null) {
                        onBack()
                    } else {
                        vm.redeemVoucher(
                            acceptedTermsVersion = if (needsTerms && termsChecked) summary.currentTermsVersion else null,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = redemption.receipt != null || (
                    summary != null && !credits.loading && !pending && (waiting != null || code.isNotBlank()) &&
                        (!needsTerms || termsChecked)
                    ),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                    if (pending) com.piyushdoorwar.ahaarly.ui.components.ActivityProgress(
                        Modifier.size(18.dp), LocalAhaarlyColors.current.onPrimary)
                    else if (redemption.receipt != null) com.piyushdoorwar.ahaarly.ui.components.SaveTick(
                        tick.value, LocalAhaarlyColors.current.onPrimary)
                    Text(if (pending) "Redeeming…" else if (redemption.receipt != null) "Done" else "Redeem")
                }
            }
        },
        groupSpacing = AhaarlySpacing.xl,
    ) {
        item {
            if (summary == null) {
                SettingsStatusCard {
                    Text(
                        if (credits.loading) "Loading credits…" else credits.error ?: "Credits are unavailable.",
                        color = if (credits.error == null) colors.muted else colors.warning,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (!credits.loading) TextButton(onClick = vm::refreshCredits) { Text("Retry") }
                }
            } else if (waiting != null) {
                // HA-48: a waiting voucher shows its credits and dates in place of the code field.
                SettingsStatusCard {
                    Text("${waiting.credits} credits", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.shakeOn(redemptionError))
                    Text(com.piyushdoorwar.ahaarly.core.credits.waitingVoucherLine(waiting), color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium)
                }
                // UC-34: a different code can always be entered, whichever button opened this page.
                if (redemption.receipt == null) TextButton(enabled = !pending, onClick = vm::clearVoucherRedemption) { Text("Have a code?") }
            } else {
                SettingsSection("Voucher code", separated = false) {
                    UnlearnedInput {
                        OutlinedTextField(
                            value = code,
                            onValueChange = {
                                vm.updateVoucherCode(it)
                            },
                            modifier = Modifier.fillMaxWidth().shakeOn(redemptionError),
                            colors = ahaarlyOutlinedFieldColors(),
                            label = { Text("Voucher code") },
                            singleLine = true,
                            enabled = !pending && redemption.receipt == null,
                            // HA-70a / SEC-15: a voucher code is never kept: no autocorrect here, and UnlearnedInput
                            // asks the keyboard for no suggestions and no learning.
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Done,
                            ),
                        )
                    }
                    Text(
                        "Voucher codes are case-insensitive; spaces and dashes are ignored.",
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (needsTerms) {
            item {
                SettingsSection("Updated Terms of Service", separated = false) {
                    // HA-70b: one quiet panel; the box, a 12dp gap, then the label, with the Read link under
                    // the label sharing its left edge.
                    Column(
                        Modifier.fillMaxWidth().background(colors.surfaceRaised, MaterialTheme.shapes.large)
                            .padding(AhaarlySpacing.l),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                value = termsChecked,
                                enabled = !pending,
                                role = Role.Checkbox,
                                onValueChange = {
                                    termsCheckedState.value = it
                                    vm.clearVoucherRedemptionError()
                                },
                            ),
                            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
                        ) {
                            Box(Modifier.padding(top = AhaarlySpacing.m).size(24.dp), contentAlignment = Alignment.Center) {
                                Checkbox(
                                    checked = termsChecked,
                                    onCheckedChange = null,
                                    enabled = !pending,
                                )
                            }
                            Text(
                                "I agree to the updated Terms of Service",
                                modifier = Modifier.weight(1f).padding(vertical = AhaarlySpacing.m),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        TextButton(onClick = onOpenTerms, enabled = !pending, modifier = Modifier.padding(start = 24.dp)) {
                            Text("Read the updated Terms of Service")
                        }
                    }
                }
            }
        }
        if (redemptionError != null) {
            item {
                Text(
                    redemptionError,
                    color = colors.warning,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        redemption.receipt?.let { receipt ->
            item {
                Box {
                    VoucherRedemptionReceiptCard(receipt)
                    com.piyushdoorwar.ahaarly.ui.components.Celebration(celebrate, Modifier.matchParentSize())
                }
            }
        }
    }
}

@Composable
private fun VoucherRedemptionReceiptCard(receipt: VoucherRedemptionReceipt) {
    val colors = LocalAhaarlyColors.current
    SettingsStatusCard {
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            Text("Voucher redeemed", style = MaterialTheme.typography.titleMedium)
            Text("${receipt.creditsAdded} credits added.", color = colors.ink)
            if (receipt.debtRepaidMicro > 0) {
                Text(
                    "${com.piyushdoorwar.ahaarly.core.credits.formatCreditAmount(receipt.debtRepaidMicro)} credits repaid an existing balance.",
                    color = colors.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                "Expires ${voucherExpiry(receipt.expiresAt)} IST",
                color = colors.muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun voucherExpiry(value: String): String =
    DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)
        .withZone(ZoneId.of("Asia/Kolkata"))
        .format(Instant.parse(value))
