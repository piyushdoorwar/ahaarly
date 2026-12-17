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
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val count = NumberFormat.getIntegerInstance()
private fun tokens(value: Long) = count.format(value)
private fun purposeLabel(purpose: String) = when (purpose) {
    "chat" -> "Chat"
    "my_food" -> "My Foods"
    "chat_label_text" -> "Chat · label OCR text"
    "chat_label_image" -> "Chat · label image"
    "my_food_label_text" -> "My Foods · label OCR text"
    "my_food_label_image" -> "My Foods · label image"
    "barcode_web_search" -> "Barcode web search (tokens only)"
    "title" -> "Chat titles"
    else -> purpose.replace('_', ' ').replaceFirstChar(Char::uppercase)
}

/** UL-02, UL-07, HA-72: period selector, headline credits and tokens, tokens over time, token mix, purpose, then the calls. */
@Composable
fun UsageScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val rows by vm.usage.collectAsStateWithLifecycle()
    val credits by vm.credits.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val clearFeedback by vm.usageClear.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshCredits() }
    var period by rememberSaveable { mutableStateOf(UsagePeriod.WEEK) }
    var showFeatures by rememberSaveable { mutableStateOf(false) }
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
    val time = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH) }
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
                credits.summary?.let { Text("Available balance: ${it.balanceCredits} credits", color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
                if (summary.uncreditedCalls > 0) {
                    Text(
                        "${summary.uncreditedCalls} ${if (summary.uncreditedCalls == 1) "call has" else "calls have"} no credit record yet.",
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.l)) {
                    Column(Modifier.weight(1f)) { Headline("Tokens", tokens(summary.mix.total)) }
                    Column(Modifier.weight(1f)) { Headline("Calls", summary.calls.size.toString()) }
                }
            }
        }
        item { TokenBars(summary.buckets, period, zone) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("Token mix", style = MaterialTheme.typography.titleMedium)
                val mix = summary.mix
                val parts = listOf(
                    Triple(colors.series1, "Input", mix.input), Triple(colors.series2, "Output", mix.output),
                    Triple(colors.series3, "Cache write", mix.cacheWrite), Triple(colors.series4, "Cache read", mix.cacheRead),
                )
                SegmentedBar(parts.map { it.first to it.third.toDouble() },
                    parts.joinToString { "${it.second} ${tokens(it.third)} tokens" })
                parts.forEach { (color, label, value) ->
                    val share = if (mix.total > 0) (value * 100.0 / mix.total).roundToInt() else 0
                    SwatchRow(color, label, tokens(value), "$share%")
                }
            }
        }
        if (summary.byPurpose.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                SettingsDisclosure("Usage by feature", showFeatures) { showFeatures = !showFeatures }
                if (showFeatures) summary.byPurpose.forEach { part ->
                    Row(Modifier.fillMaxWidth().padding(vertical = AhaarlySpacing.xs)) {
                        Text(purposeLabel(part.purpose), Modifier.weight(1f).alignByBaseline())
                        Text("${part.calls} ${if (part.calls == 1) "call" else "calls"} · ${tokens(part.tokens)}",
                            Modifier.alignByBaseline(), color = colors.muted, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
        if (summary.calls.isNotEmpty()) item { SettingsDisclosure("API call history", showCalls) { showCalls = !showCalls } }
        else item { Text("No Claude calls in this period.", color = colors.muted) }
        if (showCalls) summary.calls.groupBy(summary::dayOf).forEach { (day, calls) ->
            item(key = "day-$day") {
                Text(if (day == today) "Today" else day.format(dayLabel), style = MaterialTheme.typography.labelMedium,
                    color = colors.muted, modifier = Modifier.padding(top = AhaarlySpacing.xs))
            }
            itemsIndexed(calls, key = { _, call -> call.id }) { index, call ->
                Column {
                    BetweenRowsDivider(index, modifier = Modifier.padding(bottom = AhaarlySpacing.s))
                    Row(Modifier.fillMaxWidth()) {
                        Text("${Instant.ofEpochMilli(call.at).atZone(zone).format(time)} · ${purposeLabel(call.purpose)}",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(tokens(call.total), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                    }
                    Text("${call.model} · in ${tokens(call.input)} · out ${tokens(call.output)} · cache ${tokens(call.cacheRead)}",
                        color = colors.muted, style = MaterialTheme.typography.bodySmall)
                    call.creditsMicro?.let { credits ->
                        Text("${formatCreditAmount(credits)} credits",
                            color = colors.muted, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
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
                Text("This removes all saved API usage rows.")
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

@Composable
private fun Headline(label: String, value: String) {
    val colors = LocalAhaarlyColors.current
    CompactInfoGroup {
        Text(label, color = colors.muted, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.ink)
    }
}

/** UL-02: one-colour columns, recessive baseline, peak labelled, tap a column to read it. */
@Composable
private fun TokenBars(buckets: List<UsageBucket>, period: UsagePeriod, zone: ZoneId) {
    val colors = LocalAhaarlyColors.current
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    val peak = buckets.maxOfOrNull { it.tokens } ?: 0L
    val peakIndex = buckets.indexOfFirst { it.tokens == peak && peak > 0 }
    val format = DateTimeFormatter.ofPattern(if (period == UsagePeriod.TODAY) "HH:mm" else "EEE d MMM", Locale.ENGLISH)
    fun label(index: Int) = Instant.ofEpochMilli(buckets[index].start).atZone(zone).format(format)
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        CompactInfoGroup {
            Text(if (period == UsagePeriod.TODAY) "Tokens per hour" else "Tokens per day", style = MaterialTheme.typography.titleMedium)
            val shown = selected ?: peakIndex.takeIf { it >= 0 }
            Text(shown?.let { "${label(it)} · ${tokens(buckets[it].tokens)} tokens${if (selected == null) " (peak)" else ""}" }
                ?: "No usage yet", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        Canvas(
            Modifier.fillMaxWidth().height(140.dp)
                .semantics { contentDescription = buckets.indices.joinToString { "${label(it)} ${buckets[it].tokens} tokens" } }
                .pointerInput(buckets) {
                    detectTapGestures { tap ->
                        val index = (tap.x / (size.width / buckets.size.toFloat())).toInt().coerceIn(0, buckets.lastIndex)
                        selected = if (selected == index) null else index
                    }
                },
        ) {
            val slot = size.width / buckets.size
            val gap = (slot * 0.25f).coerceAtMost(8.dp.toPx()).coerceAtLeast(2.dp.toPx())
            val radius = 4.dp.toPx().coerceAtMost((slot - gap) / 2)
            buckets.forEachIndexed { index, bucket ->
                if (bucket.tokens <= 0 || peak <= 0) return@forEachIndexed
                val height = (size.height * bucket.tokens / peak.toFloat()).coerceAtLeast(2.dp.toPx())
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
