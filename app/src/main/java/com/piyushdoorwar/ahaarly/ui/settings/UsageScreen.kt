package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.components.CompactInfoGroup
import com.piyushdoorwar.ahaarly.ui.components.BetweenRowsDivider
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.credits.formatCreditAmount
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.core.usage.UsageBucket
import com.piyushdoorwar.ahaarly.core.usage.UsageCall
import com.piyushdoorwar.ahaarly.core.usage.UsageFeature
import com.piyushdoorwar.ahaarly.core.usage.UsagePeriod
import com.piyushdoorwar.ahaarly.core.usage.UsageSummary
import com.piyushdoorwar.ahaarly.ui.components.SegmentedBar
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.components.SwatchRow
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** UL-09, UL-07, HA-72: period selector, credits used, credits over time, where credits went, then the requests. No model names or tokens. */
@Composable
fun UsageScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val rows by vm.usage.collectAsStateWithLifecycle()
    val credits by vm.credits.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val clearFeedback by vm.usageClear.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshCredits() }
    var period by rememberSaveable { mutableStateOf(UsagePeriod.WEEK) }
    var showCalls by rememberSaveable { mutableStateOf(false) }
    var usageOptions by rememberSaveable { mutableStateOf(false) }
    var clearRequested by remember { mutableStateOf(false) }
    val usageOpener = remember { FocusRequester() }
    val periodFallback = remember { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    // Keep the sheet-to-confirmation transition within one focus ownership chain.
    LaunchedEffect(clearFeedback.dialogOpen) {
        if (clearFeedback.dialogOpen) usageOptions = false
    }
    modalFocus.RestoreWhenClosed(usageOptions || clearFeedback.dialogOpen,
        preferFallback = clearRequested && clearFeedback.cleared)
    val zone = ZoneId.systemDefault()
    val today = DayBoundary.dayOf(Instant.now(), zone)
    val all = remember(rows) {
        rows.map { UsageCall(it.created_at, it.purpose, it.model, it.input_tokens, it.output_tokens,
            it.cache_creation_tokens, it.cache_read_tokens, it.id, it.credits_micro) }
    }
    val summary = remember(all, period, today, zone) { UsageSummary(all, period, today, zone) }
    // LK-92: request times follow the phone's 12 or 24-hour setting.
    val time = remember { com.piyushdoorwar.ahaarly.ui.components.AppClock.format }
    val dayLabel = remember { DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH) }

    SettingsPage("Usage", onBack, groupSpacing = AhaarlySpacing.xl) {
        item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (LocalDensity.current.fontScale > 1.3f && maxWidth < 360.dp) {
                    Column(Modifier.fillMaxWidth().selectableGroup()) {
                        UsagePeriod.entries.forEach { option ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .then(if (period == option) Modifier.focusRequester(periodFallback) else Modifier)
                                .selectable(period == option, role = Role.RadioButton, onClick = { period = option }),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(period == option, onClick = null)
                                Text(option.label)
                            }
                        }
                    }
                } else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    UsagePeriod.entries.forEachIndexed { index, option ->
                        SegmentedButton(period == option, { period = option },
                            SegmentedButtonDefaults.itemShape(index, UsagePeriod.entries.size),
                            modifier = Modifier.heightIn(min = 48.dp)
                                .then(if (period == option) Modifier.focusRequester(periodFallback) else Modifier)) { Text(option.label) }
                    }
                }
            }
        }
        item {
            SettingsStatusCard {
                val amount = when {
                    summary.calls.isEmpty() -> "No AI requests yet"
                    summary.creditedCalls == 0 -> "—"
                    else -> "${formatCreditAmount(summary.creditsMicro)} credits"
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                    CompactInfoGroup(Modifier.weight(1f)) {
                        Text("Credits used", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                        Text(amount, style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"))
                    }
                    if (rows.isNotEmpty()) TooltipIconButton(AppIcons.more, "Usage options", tint = colors.muted,
                        enabled = !clearFeedback.busy, modifier = Modifier.focusRequester(usageOpener)) {
                        clearRequested = false
                        modalFocus.capture(usageOpener, periodFallback)
                        usageOptions = true
                    }
                }
                val supporting = listOfNotNull(
                    summary.calls.size.takeIf { it > 0 }?.let { "$it ${if (it == 1) "AI request" else "AI requests"}" },
                    credits.summary?.let { "Balance ${it.balanceCredits} credits" },
                ).joinToString(" · ")
                if (supporting.isNotEmpty()) Text(supporting, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                if (summary.uncreditedCalls > 0) {
                    Text(
                        "${summary.uncreditedCalls} ${if (summary.uncreditedCalls == 1) "request is" else "requests are"} still being counted.",
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        // LK-94: an empty period shows no empty chart or breakdown.
        if (summary.calls.isNotEmpty()) item { CreditBars(summary.buckets, period, zone) }
        if (summary.calls.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("Where credits went", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                val swatches = listOf(colors.series1, colors.series2, colors.series3, colors.series4)
                val parts = summary.byFeature
                SegmentedBar(parts.mapIndexed { index, part -> swatches[index] to part.creditsMicro.toDouble() },
                    parts.joinToString { "${it.feature.label} ${formatCreditAmount(it.creditsMicro)} credits" })
                parts.forEachIndexed { index, part ->
                    val share = if (summary.creditsMicro > 0) (part.creditsMicro * 100.0 / summary.creditsMicro).roundToInt() else 0
                    SwatchRow(swatches[index], part.feature.label, formatCreditAmount(part.creditsMicro), "$share%")
                }
            }
        }
        if (summary.calls.isNotEmpty()) item { SettingsDisclosure("Request history", showCalls) { showCalls = !showCalls } }
        else item {
            Column {
                Text("No AI requests in this period.", color = colors.muted)
                Text(USAGE_EMPTY_HINT, color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (showCalls) summary.calls.groupBy(summary::dayOf).forEach { (day, calls) ->
            item(key = "day-$day") {
                Text(if (day == today) "Today" else day.format(dayLabel), style = MaterialTheme.typography.labelMedium,
                    color = colors.muted, modifier = Modifier.padding(top = AhaarlySpacing.xs))
            }
            itemsIndexed(calls, key = { _, call -> call.id }) { index, call ->
                Column {
                    BetweenRowsDivider(index, modifier = Modifier.padding(bottom = AhaarlySpacing.s))
                    Row(Modifier.fillMaxWidth()) {
                        Text("${Instant.ofEpochMilli(call.at).atZone(zone).format(time)} · ${UsageFeature.of(call.purpose).label}",
                            Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyMedium)
                        val credit = call.creditsMicro
                        Text(if (credit != null) "${formatCreditAmount(credit)} credits" else "Counting",
                            Modifier.alignByBaseline(), color = if (credit != null) colors.ink else colors.muted,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
        if (clearFeedback.cleared) item {
            Text("Usage log cleared.", color = colors.accent,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
    if (usageOptions && !clearFeedback.dialogOpen) ActionSheet(onDismiss = { usageOptions = false }, title = "Usage options") {
        ActionSheetRow("Clear usage log", icon = AppIcons.delete, danger = true, enabled = !clearFeedback.busy) {
            clearRequested = true
            vm.requestUsageClear()
        }
    }
    if (clearFeedback.dialogOpen) AlertDialog(
        onDismissRequest = vm::cancelUsageClear, title = { Text("Clear usage log?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("This clears the usage history on this phone. Your credits and food logs stay as they are. It can't be undone.")
                if (clearFeedback.busy) Text("Clearing…",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                clearFeedback.error?.let {
                    Text(it, color = colors.warning,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = vm::clearUsage, enabled = !clearFeedback.busy) {
                Text(if (clearFeedback.busy) "Clearing…" else "Clear", color = colors.danger)
            }
        },
        dismissButton = { UsageClearCancel(vm::cancelUsageClear, enabled = !clearFeedback.busy) },
    )
}

/** LK-21: safe entry, including when a failed clear enables cancellation again. */
@Composable
internal fun UsageClearCancel(onClick: () -> Unit, enabled: Boolean) {
    val modifier = if (enabled) Modifier.focusRequester(rememberModalEntryFocus()) else Modifier
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text("Cancel") }
}

/** UL-09: one-colour columns of settled credits, recessive baseline, peak labelled, tap a column to read it. */
internal const val USAGE_EMPTY_HINT = "They appear here after you chat."

@Composable
private fun CreditBars(buckets: List<UsageBucket>, period: UsagePeriod, zone: ZoneId) {
    val colors = LocalAhaarlyColors.current
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    val peak = buckets.maxOfOrNull { it.creditsMicro } ?: 0L
    val peakIndex = buckets.indexOfFirst { it.creditsMicro == peak && peak > 0 }
    val format = if (period == UsagePeriod.TODAY) com.piyushdoorwar.ahaarly.ui.components.AppClock.format
        else DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    fun label(index: Int) = Instant.ofEpochMilli(buckets[index].start).atZone(zone).format(format)
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        CompactInfoGroup {
            Text(if (period == UsagePeriod.TODAY) "Credits per hour" else "Credits per day", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            val shown = selected ?: peakIndex.takeIf { it >= 0 }
            Text(shown?.let { "${label(it)} · ${formatCreditAmount(buckets[it].creditsMicro)} credits${if (selected == null) " (peak)" else ""}" }
                ?: "No usage yet", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        Canvas(
            Modifier.fillMaxWidth().height(140.dp)
                .semantics { contentDescription = buckets.indices.joinToString { "${label(it)} ${formatCreditAmount(buckets[it].creditsMicro)} credits" } }
                .pointerInput(buckets) {
                    detectTapGestures { tap ->
                        val index = (tap.x / (size.width / buckets.size.toFloat())).toInt().coerceIn(0, buckets.lastIndex)
                        selected = if (selected == index) null else index
                    }
                },
        ) {
            val slot = size.width / buckets.size
            val gap = (slot * 0.25f).coerceAtMost(8.dp.toPx()).coerceAtLeast(2.dp.toPx())
            val radius = 6.dp.toPx().coerceAtMost((slot - gap) / 2)
            buckets.forEachIndexed { index, bucket ->
                if (bucket.creditsMicro <= 0 || peak <= 0) return@forEachIndexed
                val height = (size.height * bucket.creditsMicro / peak.toFloat()).coerceAtLeast(2.dp.toPx())
                val left = index * slot + gap / 2
                val width = slot - gap
                val top = size.height - height
                // Rounded data end at the top, square at the baseline.
                val path = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, left + width, size.height,
                        topLeftCornerRadius = CornerRadius(radius), topRightCornerRadius = CornerRadius(radius)))
                }
                drawPath(path, if (selected == null || selected == index) colors.accent else colors.accent.copy(alpha = 0.35f), style = Fill)
            }
            drawRect(colors.border, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(label(0), Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.labelSmall)
            Text(label(buckets.lastIndex), color = colors.muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}
