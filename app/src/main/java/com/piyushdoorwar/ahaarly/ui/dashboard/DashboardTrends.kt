package com.piyushdoorwar.ahaarly.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import com.piyushdoorwar.ahaarly.ui.components.SwapInPlace
import com.piyushdoorwar.ahaarly.ui.components.inPlaceMotion
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.CompactInfoGroup
import com.piyushdoorwar.ahaarly.ui.components.BetweenRowsDivider
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.dashboard.MetricDay
import com.piyushdoorwar.ahaarly.core.dashboard.WeeklyBalance
import com.piyushdoorwar.ahaarly.core.dashboard.weeklyBalance
import com.piyushdoorwar.ahaarly.core.dashboard.weeklyInsight
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.core.format.Numbers
import java.time.LocalDate

@Composable
internal fun WeeklyCard(
    metric: DashboardMetric, points: List<MetricDay>, date: LocalDate, today: LocalDate,
    select: (LocalDate) -> Unit, state: com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus,
    headerActions: @Composable () -> Unit,
) {
    val insight = weeklyInsight(points, today)
    val colors = LocalAhaarlyColors.current
    val selected = points.first { it.date == date }
    var showValues by rememberSaveable { mutableStateOf(false) }

    DashboardCard(metric.label, summary = true, headerActions = headerActions) {
        val average = insight.average
        // DH-25: the average and the selected day share one row when the card is wide enough (300dp of content,
        // times the font scale), whatever the text; below that the selected day sits under the average.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val sideBySide = maxWidth >= 300.dp * fontScale
            // DH-54: the calories card shows the weekly balance in place of the average, unless no day can be counted.
            val balance = if (metric == DashboardMetric.CALORIES) weeklyBalance(points, today) else WeeklyBalance.Average
            val averageBlock: @Composable () -> Unit = {
                if (balance == WeeklyBalance.Average) CompactInfoGroup {
                    DashboardNote("Daily average")
                    Text(
                        average?.let { Numbers.withUnit(it, metric.unit) } ?: "—", color = if (average == null) colors.muted else colors.ink,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    )
                    DashboardNote(if (average == null) "No data on completed days"
                        else "${insight.dataDays} of ${points.count { it.date < today }} days")
                } else WeeklyBalanceColumn(balance)
            }
            if (sideBySide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.l)) {
                    averageBlock()
                    SelectedDay(metric, selected, today, state, Modifier.weight(1f), end = true)
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    averageBlock()
                    SelectedDay(metric, selected, today, state, Modifier.fillMaxWidth(), end = false)
                }
            }
        }
        if (metric != DashboardMetric.CALORIES && insight.targetDays > 0) {
            DashboardNote("Target met on ${insight.reachedDays} of ${insight.targetDays} days with a target")
        }

        WeekChart(metric, points, date, today, select)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button, onClickLabel = if (showValues) "Hide daily values" else "Show daily values") {
                    showValues = !showValues
                }
                .semantics { stateDescription = if (showValues) "Expanded" else "Collapsed" }
                .padding(horizontal = AhaarlySpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Daily values", Modifier.weight(1f), color = colors.accent, style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(AppIcons.next), null,
                Modifier.size(18.dp).rotate(if (showValues) 270f else 90f), tint = colors.accent)
        }
        if (showValues) {
            Column(Modifier.selectableGroup()) {
                points.forEachIndexed { index, point ->
                    BetweenRowsDivider(index)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .background(if (point.date == date) colors.primaryTint else colors.surfaceRaised)
                            .selectable(point.date == date, role = Role.RadioButton, onClick = { select(point.date) })
                            .padding(horizontal = AhaarlySpacing.s, vertical = AhaarlySpacing.s),
                        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            point.dayLabel(today), Modifier.weight(1f),
                            color = if (point.date == date) colors.accent else colors.ink,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        CompactInfoGroup(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(point.actualLabel(metric), style = MaterialTheme.typography.titleSmall,
                                textAlign = TextAlign.End)
                            Text(point.targetLabel(metric), color = colors.muted,
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
}

/** DH-54, DH-56..58: one ink colour for under, over and on track; TalkBack reads the column as one item. */
@Composable
private fun WeeklyBalanceColumn(balance: WeeklyBalance) {
    val colors = LocalAhaarlyColors.current
    val result = balance as? WeeklyBalance.Result
    val spoken = result?.spoken() ?: "Weekly balance, no data on completed days"
    CompactInfoGroup(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        DashboardNote("Weekly balance")
        Text(result?.headline() ?: "—", color = if (result == null) colors.muted else colors.ink,
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"))
        if (result != null) DashboardNote(result.amounts())
        DashboardNote(result?.coverage ?: "No data on completed days")
    }
}

@Composable
private fun SelectedDay(metric: DashboardMetric, point: MetricDay, today: LocalDate,
    state: com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus, modifier: Modifier = Modifier, end: Boolean = true) {
    val align = if (end) TextAlign.End else TextAlign.Start
    val colors = LocalAhaarlyColors.current
    val actual = point.actual
    val target = point.target
    val placeholder = com.piyushdoorwar.ahaarly.core.dashboard.usesMetricPlaceholder(metric.source, state, actual)
    CompactInfoGroup(modifier, horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Text(point.dayLabel(today), color = colors.accent, style = MaterialTheme.typography.titleSmall, textAlign = align)
        SwapInPlace(if (placeholder) "—" else point.actualLabel(metric)) { figure ->
            Text(figure, color = if (figure == "—") colors.muted else colors.ink,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), textAlign = align)
        }
        // DH-25: the target line wraps inside the space it is given.
        DashboardNote(point.targetLabel(metric) +
            if (target != null && actual != null) " · " + metric.difference(actual, target) else "", textAlign = align)
    }
}

@Composable
private fun WeekChart(
    metric: DashboardMetric, points: List<MetricDay>, date: LocalDate, today: LocalDate,
    select: (LocalDate) -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val color = metric.chartColor()
    val max = points.maxOf { maxOf(it.actual ?: 0.0, it.target?.toDouble() ?: 0.0) }.coerceAtLeast(1.0)
    val shape = MaterialTheme.shapes.medium
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                for (line in 1..3) {
                    val y = size.height * line / 4
                    drawLine(colors.border, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
            }
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs),
                verticalAlignment = Alignment.Top,
            ) {
                points.forEach { point ->
                    val selected = point.date == date
                    // LK-108: the highlight moves and the bars grow from their old heights; the axis stays still.
                    val fill by animateColorAsState(if (selected) colors.primaryTint else Color.Transparent, inPlaceMotion(AhaarlyMotion.SMALL), label = "Chart highlight")
                    val bar by animateColorAsState(if (selected) color else color.copy(alpha = 0.68f), inPlaceMotion(AhaarlyMotion.SMALL), label = "Chart bar")
                    val share by animateFloatAsState(((point.actual ?: 0.0) / max).toFloat(), inPlaceMotion(AhaarlyMotion.CARD), label = "Bar height")
                    Column(
                        Modifier.weight(1f).clip(shape)
                            .background(fill)
                            .selectable(selected, role = Role.RadioButton, onClick = { select(point.date) })
                            .semantics {
                                contentDescription = "${point.dayLabel(today)}, ${metric.label}, " +
                                    "${point.actualLabel(metric)}, ${point.targetLabel(metric)}"
                            }
                            .padding(vertical = AhaarlySpacing.xs),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.fillMaxWidth().height(88.dp)) {
                            val baseline = size.height - 2.dp.toPx()
                            val plotHeight = baseline - 2.dp.toPx()
                            val barWidth = size.width * 0.56f
                            val barLeft = (size.width - barWidth) / 2
                            val actual = point.actual
                            if (actual != null) {
                                val barHeight = (plotHeight * share).coerceAtLeast(3.dp.toPx())
                                drawRoundRect(
                                    color = bar,
                                    topLeft = Offset(barLeft, baseline - barHeight),
                                    size = Size(barWidth, barHeight),
                                    cornerRadius = CornerRadius(6.dp.toPx().coerceAtMost(barHeight / 2).coerceAtMost(barWidth / 2)),
                                )
                            } else {
                                drawLine(
                                    color = colors.muted,
                                    start = Offset(size.width * 0.40f, baseline),
                                    end = Offset(size.width * 0.60f, baseline),
                                    strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round,
                                )
                            }
                            point.target?.let { target ->
                                val y = baseline - plotHeight * (target / max).toFloat()
                                drawLine(
                                    color = colors.ink,
                                    start = Offset(size.width * 0.17f, y),
                                    end = Offset(size.width * 0.83f, y),
                                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                                )
                            }
                        }
                        Text(
                            point.date.dayOfMonth.toString(), Modifier.clearAndSetSemantics {},
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.accent else colors.muted,
                        )
                    }
                }
            }
        }
        if (points.any { it.target != null }) {
            Row(
                Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(width = 14.dp, height = 2.dp)) {
                    drawLine(colors.ink, Offset(0f, center.y), Offset(size.width, center.y),
                        strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
                DashboardNote("Target")
            }
        }
    }
}

private fun MetricDay.dayLabel(today: LocalDate): String =
    if (date == today) "Today · So far" else date.format(dashboardDate)

private fun MetricDay.actualLabel(metric: DashboardMetric): String =
    actual?.let { Numbers.withUnit(it, metric.unit) } ?: "No data"

private fun MetricDay.targetLabel(metric: DashboardMetric): String = dashboardTargetLabel(this, metric)

/** DH-03, UC-35: a recorded target; whether it was automatic is kept in history, not shown. */
internal fun dashboardTargetLabel(point: MetricDay, metric: DashboardMetric): String =
    point.target?.let { "Target ${Numbers.withUnit(it.toDouble(), metric.unit)}" }
        ?: "No target recorded"
