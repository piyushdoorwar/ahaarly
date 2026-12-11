package com.piyushdoorwar.ahaarly.ui.dashboard

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.MetricDay
import com.piyushdoorwar.ahaarly.core.dashboard.ReportedNutrient
import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.SourceHeaderAction
import com.piyushdoorwar.ahaarly.core.dashboard.headerAction
import com.piyushdoorwar.ahaarly.core.dashboard.usesMetricPlaceholder
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.ui.components.IconTile
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun DashboardPeriodPicker(period: DashboardPeriod, select: (DashboardPeriod) -> Unit) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.medium
    Box(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().background(colors.surfaceRaised, shape)
                .padding(4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            DashboardPeriod.entries.forEach { option ->
                val selected = period == option
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                        .background(if (selected) colors.surface else colors.surfaceRaised)
                        .selectable(selected, role = Role.Tab, onClick = { select(option) })
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        option.label, color = if (selected) colors.accent else colors.muted,
                        style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
internal fun DashboardCard(
    title: String,
    @DrawableRes icon: Int? = null,
    headerActions: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val colors = LocalAhaarlyColors.current
    Column(
        Modifier.fillMaxWidth().background(colors.surface, shape).border(1.dp, colors.border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) IconTile(icon)
            Text(
                title, Modifier.weight(1f).semantics { heading() },
                color = colors.ink, style = MaterialTheme.typography.titleMedium,
            )
            headerActions()
        }
        content()
    }
}

@Composable
internal fun NutritionCard(
    nutrients: Map<String, ReportedNutrient>, calories: MetricDay, protein: MetricDay,
    state: SourceStatus, openProfile: () -> Unit, onDetails: () -> Unit, source: @Composable () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    DashboardCard("Nutrition", AppIcons.mealUnknown, headerActions = {
        source()
        TooltipIconButton(AppIcons.visibility, "View nutrition", onClick = onDetails)
    }) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            if (maxWidth >= 250.dp * fontScale) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TodayMetric(DashboardMetric.CALORIES, calories, state, openProfile, Modifier.weight(1f))
                    TodayMetric(DashboardMetric.PROTEIN, protein, state, openProfile, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TodayMetric(DashboardMetric.CALORIES, calories, state, openProfile)
                    TodayMetric(DashboardMetric.PROTEIN, protein, state, openProfile)
                }
            }
        }
        val macros = listOf("carbs_g", "fat_g", "fiber_g").map { key ->
            requireNotNull(NutrientCatalog[key]) to nutrients[key]
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = (maxWidth / (86.dp * fontScale)).toInt().coerceIn(1, 3)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = columns,
            ) {
                macros.forEach { (nutrient, value) ->
                    Column(
                        Modifier.weight(1f).background(colors.surfaceRaised, MaterialTheme.shapes.medium)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        DashboardNote(if (nutrient.key == "carbs_g") "Carbs" else nutrient.label)
                        Text(value?.let { Numbers.withUnit(it.amount, nutrient.unit.symbol) } ?: " ",
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun HydrationCard(
    point: MetricDay, state: SourceStatus, openProfile: () -> Unit, onDetails: () -> Unit,
    addDrink: @Composable () -> Unit, source: @Composable () -> Unit,
) {
    DashboardCard("Hydration", AppIcons.drink, headerActions = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            source()
            addDrink()
            TooltipIconButton(AppIcons.visibility, "View drinks", onClick = onDetails)
        }
    }) {
        TodayMetric(DashboardMetric.FLUIDS, point, state, openProfile, emptyLabel = "No drinks logged")
    }
}

@Composable
internal fun ActivityCard(
    point: MetricDay, state: SourceStatus, openProfile: () -> Unit,
    refreshing: Boolean, canRefresh: Boolean, onRefresh: () -> Unit, source: @Composable () -> Unit,
) {
    DashboardCard("Activity", AppIcons.footsteps, headerActions = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            source()
            if (refreshing) Box(Modifier.size(48.dp).semantics { contentDescription = "Refreshing steps" },
                contentAlignment = Alignment.Center) { ActivityProgress() }
            else TooltipIconButton(AppIcons.refresh, "Refresh steps", enabled = canRefresh, onClick = onRefresh)
        }
    }) {
        TodayMetric(
            DashboardMetric.STEPS, point, state, openProfile,
            emptyLabel = "No step data",
        )
    }
}

@Composable
internal fun DashboardSourceIcon(
    source: DashboardSource, status: SourceStatus?, onConnect: () -> Unit, onRetry: () -> Unit, onUnavailable: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val kind = source.kind
    Box(Modifier.size(48.dp)) {
        when (status.headerAction) {
            SourceHeaderAction.CONNECT -> TooltipIconButton(AppIcons.link, "Connect $kind", colors.accent, onClick = onConnect)
            SourceHeaderAction.RETRY -> TooltipIconButton(AppIcons.statusFailed, "Retry $kind read", colors.warning, onClick = onRetry)
            SourceHeaderAction.UNAVAILABLE -> TooltipIconButton(AppIcons.linkOff, "Health Connect unavailable for $kind",
                colors.muted, onClick = onUnavailable)
            null -> Unit
        }
    }
}

@Composable
internal fun DashboardActions(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun DashboardOutlineAction(@DrawableRes icon: Int, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, if (enabled) colors.borderStrong else colors.border),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun TodayMetric(
    metric: DashboardMetric, point: MetricDay, state: SourceStatus, openProfile: () -> Unit,
    modifier: Modifier = Modifier, emptyLabel: String = "No data",
) {
    val colors = LocalAhaarlyColors.current
    val actual = point.actual
    val target = point.target
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DashboardNote(metric.label)
        Box {
            Text(" ", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.clearAndSetSemantics {})
            if (actual != null) {
                Text(
                    buildAnnotatedString {
                        append(Numbers.text(actual, metric.unit))
                        if (metric != DashboardMetric.STEPS) {
                            append(" ")
                            withStyle(MaterialTheme.typography.bodyMedium.toSpanStyle().merge(SpanStyle(color = colors.muted))) {
                                append(metric.unit)
                            }
                        }
                    },
                    style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"), color = colors.ink,
                )
            } else {
                val waiting = usesMetricPlaceholder(metric.source, state, actual)
                val placeholder = if (waiting) "—" else emptyLabel
                Text(placeholder, Modifier.align(Alignment.CenterStart),
                    style = if (waiting) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleMedium,
                    color = if (waiting) colors.muted else colors.ink)
            }
        }
        if (target != null) {
            DashboardNote("Target ${Numbers.withUnit(target.toDouble(), metric.unit)}")
            LinearProgressIndicator(
                progress = { ((actual ?: 0.0) / target).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(6.dp).clearAndSetSemantics {},
                color = metric.chartColor(), trackColor = colors.border,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp, drawStopIndicator = {},
            )
            if (actual != null) DashboardNote(metric.difference(actual, target))
            else if (metric == DashboardMetric.STEPS) DashboardNote("—", Modifier.clearAndSetSemantics {})
        } else {
            TextButton(onClick = openProfile, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                Icon(painterResource(AppIcons.add), null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Set target", Modifier.clearAndSetSemantics {
                    contentDescription = "Set ${metric.label.lowercase()} target"
                })
            }
        }
    }
}

@Composable
internal fun DashboardValueRow(label: String, value: ReportedNutrient, unit: String) {
    val colors = LocalAhaarlyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = colors.border)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), color = colors.body, style = MaterialTheme.typography.bodyMedium)
            Text(
                "${displayAmount(value.amount, unit)} $unit" + if (value.isPartial) " logged" else "",
                Modifier.weight(1f), color = colors.ink,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
internal fun DashboardNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun DashboardMetric.chartColor(): Color {
    val colors = LocalAhaarlyColors.current
    return when (this) {
        DashboardMetric.CALORIES, DashboardMetric.STEPS -> colors.accent
        DashboardMetric.PROTEIN -> colors.series1
        DashboardMetric.FLUIDS -> colors.series1
    }
}

internal fun DashboardMetric.difference(actual: Double, target: Int): String = when {
    actual >= target && this != DashboardMetric.CALORIES -> "Target reached"
    actual > target -> "${Numbers.withUnit(actual - target, unit)} above target"
    actual == target.toDouble() -> "At target"
    else -> "${Numbers.withUnit(target - actual, unit)} remaining"
}

private val DashboardSource.kind: String
    get() = when (this) {
        DashboardSource.NUTRITION -> "nutrition"
        DashboardSource.HYDRATION -> "drinks"
        DashboardSource.STEPS -> "steps"
    }

@Composable
internal fun SourceMessage(
    source: DashboardSource, state: SourceStatus?, connect: () -> Unit, retry: () -> Unit,
    showConnected: Boolean = false,
) {
    val kind = source.kind
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (state) {
            SourceStatus.REVOKED -> DashboardNote("Health Connect access removed")
            SourceStatus.UNAVAILABLE -> DashboardNote("Health Connect unavailable")
            SourceStatus.FAILED -> DashboardNote("Couldn't read $kind from Health Connect")
            SourceStatus.READY -> if (showConnected) DashboardNote(source.label)
            else -> Unit
        }
        state?.connectionAction?.let { DashboardOutlineAction(AppIcons.link, "$it $kind", onClick = connect) }
        if (state == SourceStatus.FAILED) DashboardOutlineAction(AppIcons.refresh, "Retry", onClick = retry)
    }
}
