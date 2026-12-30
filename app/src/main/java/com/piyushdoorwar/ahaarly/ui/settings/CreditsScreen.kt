package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.ui.components.LoadingBlocks
import com.piyushdoorwar.ahaarly.ui.components.LoadingRows
import com.piyushdoorwar.ahaarly.ui.components.settlesIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.billing.PendingPurchases
import com.piyushdoorwar.ahaarly.core.billing.PlayBillingConfig
import com.piyushdoorwar.ahaarly.core.billing.PlayBillingText
import com.piyushdoorwar.ahaarly.core.credits.CreditLot
import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.core.credits.WaitingVoucher
import com.piyushdoorwar.ahaarly.core.credits.waitingVoucherLine
import com.piyushdoorwar.ahaarly.core.credits.formatCreditAmount
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow
import com.piyushdoorwar.ahaarly.ui.components.BetweenRowsDivider
import com.piyushdoorwar.ahaarly.ui.components.CompactInfoGroup
import com.piyushdoorwar.ahaarly.ui.components.LocalHeaderIconColor
import com.piyushdoorwar.ahaarly.ui.components.RefreshActionIcon
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun CreditsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
    onUsage: () -> Unit,
    onRedeemVoucher: () -> Unit,
    onRedeemWaiting: (WaitingVoucher) -> Unit = {},
    onBuyCredits: () -> Unit = {},
) {
    val state by vm.credits.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshCredits() }
    // BL-19: a purchase sync each time the page comes to the foreground (Play build only).
    OnPageResumed(vm::syncPlayPurchases)
    // BL-11: Buy credits only in the Play build and only while the latest summary offers packs.
    val buyCredits = onBuyCredits.takeIf {
        vm.billingSupported && PlayBillingConfig.fromPlayBilling(state.summary?.playBilling) is PlayBillingConfig.Available
    }
    val colors = LocalAhaarlyColors.current

    SettingsPage("Credits", onBack, groupSpacing = AhaarlySpacing.xl, actions = {
        // UC-01 / HA-70: refresh is a page action in the header, not a button in the balance card.
        // HA-70c: the icon keeps its slot and spins while refreshing; no text is added to the page.
        RefreshActionIcon("Refresh credits", "Refreshing credits", state.loading, tint = LocalHeaderIconColor.current ?: colors.ink, onClick = vm::refreshCredits)
    }) {
        item {
            // LK-103: the first summary fades in where the rows stood; a refresh changes it in place.
            val settle = Modifier.settlesIn(state.summary == null)
            when {
                state.summary == null -> Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xl)) {
                    // UC-26, UC-27: rows while the first summary loads, then the reason with Retry.
                    if (state.loading) LoadingBlocks("credits", LoadingRows, onRetry = vm::refreshCredits)
                    else SettingsStatusCard {
                        Text(state.error ?: creditsLoadError(null), color = colors.warning, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        TextButton(onClick = vm::refreshCredits) { Text("Retry") }
                    }
                    PrimaryButton(onClick = onRedeemVoucher, modifier = Modifier.fillMaxWidth()) { Text("Redeem voucher") }
                }
                else -> CreditsSummaryContent(state, vm::refreshCredits, onRedeemVoucher, onRedeemWaiting, buyCredits, settle)
            }
        }
        item { AppNavigationRow("Usage", onUsage, "AI requests and credits used", icon = AppIcons.dashboard) }
    }
}

@Composable
private fun CreditsSummaryContent(
    state: CreditsLoadState,
    onRefresh: () -> Unit,
    onRedeemVoucher: () -> Unit,
    onRedeemWaiting: (WaitingVoucher) -> Unit,
    onBuyCredits: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val summary = checkNotNull(state.summary)
    val colors = LocalAhaarlyColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xl)) {
        SettingsStatusCard {
            Text("Available balance", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            Text("${summary.balanceCredits} credits", style = MaterialTheme.typography.headlineMedium)
            // BL-22: an owed balance after a refund (both builds; debt also comes from HA-33).
            PlayBillingText.owedLine(summary.debtMicro)?.let {
                Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
            if (state.error != null) {
                // UC-27: the remembered balance says how old it is; offline that is all there is to say.
                val updated = lastUpdated(state.updatedAt, java.time.ZonedDateTime.now())
                updated?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
                if (updated == null || com.piyushdoorwar.ahaarly.ui.components.rememberOnline()) Text(state.error, color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onRefresh, enabled = !state.loading) { Text("Retry") }
            }
        }
        // BL-11: directly below the balance card, the page's primary button while packs are offered.
        if (onBuyCredits != null) {
            PrimaryButton(onClick = onBuyCredits, modifier = Modifier.fillMaxWidth()) { Text(PlayBillingText.PAGE_TITLE) }
        }
        // BL-21: payments Google Play has not confirmed yet, until the server no longer lists them.
        val pending = PendingPurchases.fromElement(summary.pendingPurchases)
        if (pending.isNotEmpty()) {
            val packs = (PlayBillingConfig.fromPlayBilling(summary.playBilling) as? PlayBillingConfig.Available)?.packs.orEmpty()
            SettingsSection(PlayBillingText.PAYMENT_PENDING_SECTION, separated = false) {
                pending.forEachIndexed { index, purchase ->
                    if (index > 0) BetweenRowsDivider(index)
                    CompactInfoGroup(Modifier.fillMaxWidth()) {
                        Text(PlayBillingText.pendingTitle(purchase.productId, packs), color = colors.ink,
                            style = MaterialTheme.typography.bodyMedium)
                        Text(PlayBillingText.pendingSince(purchase.since), color = colors.muted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        // HA-48: vouchers assigned to this account wait below the balance, each with its own Redeem.
        if (summary.waitingVouchers.isNotEmpty()) {
            SettingsSection("Waiting for you", separated = false) {
                summary.waitingVouchers.forEachIndexed { index, voucher ->
                    if (index > 0) BetweenRowsDivider(index)
                    WaitingVoucherRow(voucher) { onRedeemWaiting(voucher) }
                }
            }
        }
        // BL-11: Redeem voucher is primary unless Buy credits shows, then it takes the secondary style.
        // UC-34: a waiting voucher has its own Redeem above; only a different code needs another way in.
        if (summary.waitingVouchers.isNotEmpty()) {
            TextButton(onClick = onRedeemVoucher, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Have a code?") }
        } else if (onBuyCredits != null) {
            OutlinedButton(onClick = onRedeemVoucher, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Redeem voucher")
            }
        } else {
            PrimaryButton(onClick = onRedeemVoucher, modifier = Modifier.fillMaxWidth()) { Text("Redeem voucher") }
        }
        SettingsSection("Today's use", separated = false) {
            val used = summary.today.usedMicro
            val cap = summary.today.dailyCapMicro
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                Text("Used today", Modifier.weight(1f), color = colors.ink, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${formatCreditAmount(used)} of ${formatCreditAmount(cap)} credits",
                    color = colors.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            LinearProgressIndicator(
                progress = { if (cap > 0) (used.toFloat() / cap).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.surfaceRaised,
            )
            Text("Resets at ${resetTime(summary)} IST", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        SettingsSection("Approximate cost per action", separated = false) {
            val costs = summary.approximateCosts
            if (costs.available) {
                CreditCostRow("Typed meal", costs.typedMealMicro)
                CreditCostRow("Meal photo", costs.mealPhotoMicro)
                CreditCostRow("Barcode web search", costs.barcodeWebSearchMicro)
            } else {
                Text(costs.note ?: "Costs depend on use.", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        SettingsSection("Credit lots", separated = false) {
            if (summary.lots.isEmpty()) {
                Text("No active credits.", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            } else {
                summary.lots.forEachIndexed { index, lot ->
                    if (index > 0) BetweenRowsDivider(index)
                    CreditLotRow(lot)
                }
            }
        }
    }
}

@Composable
private fun WaitingVoucherRow(voucher: WaitingVoucher, onRedeem: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        CompactInfoGroup(Modifier.weight(1f)) {
            Text("${voucher.credits} credits", color = colors.ink, style = MaterialTheme.typography.bodyMedium)
            Text(waitingVoucherLine(voucher), color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = onRedeem) { Text("Redeem") }
    }
}

@Composable
private fun CreditCostRow(label: String, microCredits: Long?) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        Text(label, Modifier.weight(1f), color = colors.ink, style = MaterialTheme.typography.bodyMedium)
        Text(
            microCredits?.let { "${formatCreditAmount(it)} credits" } ?: "Not measured",
            color = colors.muted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun CreditLotRow(lot: CreditLot) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        CompactInfoGroup(Modifier.weight(1f)) {
            Text(lot.source.creditLotLabel(), color = colors.ink, style = MaterialTheme.typography.bodyMedium)
            Text("Expires ${expiryDate(lot)}", color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            "${formatCreditAmount(lot.remainingMicro)} credits",
            color = colors.ink,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun String.creditLotLabel(): String = when (this) {
    "voucher" -> "Voucher"
    // BL-11: a lot that came from a purchase is labelled "Credit pack" (HA-70).
    "play" -> "Credit pack"
    "admin" -> "Ahaarly grant"
    else -> replace('_', ' ').replaceFirstChar(Char::uppercase)
}

private fun expiryDate(lot: CreditLot): String =
    runCatching {
        DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Kolkata"))
            .format(Instant.parse(lot.expiresAt))
    }.getOrDefault(lot.expiresAt)

private fun resetTime(summary: CreditsSummary): String =
    runCatching {
        DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Kolkata"))
            .format(Instant.parse(summary.today.resetsAt))
    }.getOrDefault(summary.today.resetsAt)
