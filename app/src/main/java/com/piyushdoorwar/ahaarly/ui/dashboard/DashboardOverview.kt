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
import com.piyushdoorwar.ahaarly.ui.components.CompactInfoGroup
import com.piyushdoorwar.ahaarly.ui.components.BetweenRowsDivider
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.MetricDay
import com.piyushdoorwar.ahaarly.core.dashboard.ReportedNutrient
import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.SourceHeaderAction
import com.piyushdoorwar.ahaarly.core.dashboard.headerAction
import com.piyushdoorwar.ahaarly.core.dashboard.usesMetricPlaceholder
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.goal.AutomaticGoal
import com.piyushdoorwar.ahaarly.core.goal.AutomaticProtein
import com.piyushdoorwar.ahaarly.ui.components.RowGlyph
import com.piyushdoorwar.ahaarly.ui.components.EmptyDrawing
import com.piyushdoorwar.ahaarly.ui.components.EmptyState
import com.piyushdoorwar.ahaarly.ui.components.RefreshActionIcon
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
                .padding(AhaarlySpacing.xxs).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs),
        ) {
            DashboardPeriod.entries.forEach { option ->
                val selected = period == option
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                        .background(if (selected) colors.surface else colors.surfaceRaised)
                        // LK-95: the selected segment has an accent border as well as its fill.
                        .then(if (selected) Modifier.border(1.5.dp, colors.accent, shape) else Modifier)
                        .selectable(selected, role = Role.Tab, onClick = { select(option) })
                        .padding(horizontal = AhaarlySpacing.s, vertical = AhaarlySpacing.s),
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
    summary: Boolean = false,
    headerActions: @Composable () -> Unit = {},
    contentGap: androidx.compose.ui.unit.Dp = AhaarlySpacing.m,
    content: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val colors = LocalAhaarlyColors.current
    Column(
        Modifier.fillMaxWidth().background(if (summary) colors.surfaceRaised else colors.surface, shape)
            .then(if (summary) Modifier else Modifier.border(1.dp, colors.border, shape)).padding(AhaarlySpacing.l),
        verticalArrangement = Arrangement.spacedBy(contentGap),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                if (summary) Icon(painterResource(icon), null, Modifier.size(20.dp), tint = colors.ink)
                else RowGlyph(icon)
            }
            Text(
                title, Modifier.weight(1f).semantics { heading() },
                color = colors.ink, style = MaterialTheme.typography.titleMedium,
            )
            headerActions()
        }
        content()
    }
}

/** CG-09a, CG-10, CG-16, PT-17: today's target in Automatic mode; all false or null in Fixed mode. */
internal data class AutoTargetState(
    /** The Auto button's TalkBack label; null when there is no automatic number today. */
    val autoLabel: String? = null,
    val pending: Boolean = false,
    val needsDetails: Boolean = false,
    val readFailed: Boolean = false,
    val name: String = "calorie goal",
)

@Composable
internal fun NutritionCard(
    nutrients: Map<String, ReportedNutrient>, calories: MetricDay, protein: MetricDay,
    state: SourceStatus, openProfile: () -> Unit, onDetails: () -> Unit,
    calorieTarget: AutoTargetState = AutoTargetState(), onAuto: () -> Unit = {}, onRetryGoal: () -> Unit = {},
    proteinTarget: AutoTargetState = AutoTargetState(), onProteinAuto: () -> Unit = {},
    source: @Composable () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    DashboardCard("Nutrition", AppIcons.mealUnknown, summary = true, headerActions = {
        source()
        // CG-09a: a failed read for the automatic goal shows the DH-17 read-failed icon on this card.
        if (calorieTarget.readFailed || proteinTarget.readFailed) TooltipIconButton(AppIcons.statusFailed, "Retry ${if (calorieTarget.readFailed) calorieTarget.name else proteinTarget.name} read", colors.warning,
            onClick = onRetryGoal)
        TooltipIconButton(AppIcons.next, "View nutrition", colors.muted, onClick = onDetails)
    }) {
        // LK-61: a day with no food shows the 64dp drawing above one line instead of empty figures.
        if (state == SourceStatus.READY && calories.actual == null && nutrients.isEmpty()) {
            EmptyState(EmptyDrawing.DASHBOARD, "No food logged for this day yet.", size = 64.dp)
            return@DashboardCard
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            if (maxWidth >= 250.dp * fontScale) {
                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.l)) {
                    TodayMetric(DashboardMetric.CALORIES, calories, state, openProfile, Modifier.weight(1f),
                        autoTarget = calorieTarget, onAuto = onAuto)
                    TodayMetric(DashboardMetric.PROTEIN, protein, state, openProfile, Modifier.weight(1f),
                        autoTarget = proteinTarget, onAuto = onProteinAuto)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                    TodayMetric(DashboardMetric.CALORIES, calories, state, openProfile, autoTarget = calorieTarget, onAuto = onAuto)
                    TodayMetric(DashboardMetric.PROTEIN, protein, state, openProfile, autoTarget = proteinTarget,
                        onAuto = onProteinAuto)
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
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                maxItemsInEachRow = columns,
            ) {
                macros.forEach { (nutrient, value) ->
                    val label = if (nutrient.key == "carbs_g") "Carbs" else nutrient.label
                    CompactInfoGroup(Modifier.weight(1f)) {
                        DashboardNote(label)
                        // LK-88: a missing value shows a dash and is read as not logged.
                        Text(value?.let { Numbers.withUnit(it.amount, nutrient.unit.symbol) } ?: com.piyushdoorwar.ahaarly.core.format.Spoken.MISSING_VALUE,
                            Modifier.then(if (value == null) Modifier.semantics {
                                contentDescription = com.piyushdoorwar.ahaarly.core.format.Spoken.notLogged(label) } else Modifier),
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
    DashboardCard("Hydration", AppIcons.drink, summary = true, headerActions = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            source()
            addDrink()
            TooltipIconButton(AppIcons.next, "View drinks", LocalAhaarlyColors.current.muted, onClick = onDetails)
        }
    }) {
        TodayMetric(DashboardMetric.FLUIDS, point, state, openProfile, emptyLabel = "No drinks logged. Tap + to add one.")
    }
}

@Composable
internal fun ActivityCard(
    point: MetricDay, state: SourceStatus, openProfile: () -> Unit,
    refreshing: Boolean, canRefresh: Boolean, onRefresh: () -> Unit, source: @Composable () -> Unit,
) {
    DashboardCard("Activity", AppIcons.footsteps, summary = true, headerActions = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            source()
            RefreshActionIcon("Refresh steps", "Refreshing steps", refreshing, enabled = canRefresh, onClick = onRefresh)
        }
    }) {
        TodayMetric(
            DashboardMetric.STEPS, point, state, openProfile,
            emptyLabel = "No steps recorded yet today.",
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
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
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
        contentPadding = PaddingValues(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
    ) {
        Icon(painterResource(icon), null, Modifier.size(18.dp))
        Spacer(Modifier.width(AhaarlySpacing.s))
        Text(label)
    }
}

@Composable
private fun TodayMetric(
    metric: DashboardMetric, point: MetricDay, state: SourceStatus, openProfile: () -> Unit,
    modifier: Modifier = Modifier, emptyLabel: String = "No data",
    autoTarget: AutoTargetState = AutoTargetState(), onAuto: () -> Unit = {},
) {
    val colors = LocalAhaarlyColors.current
    val actual = point.actual
    val target = point.target
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        CompactInfoGroup {
            DashboardNote(metric.label)
            Box {
                Text(" ", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.clearAndSetSemantics {})
                if (actual != null) {
                    Text(
                        buildAnnotatedString {
                            append(Numbers.text(actual, metric.unit))
                            if (metric != DashboardMetric.STEPS) {
                                append(" ")
                                withStyle(MaterialTheme.typography.labelSmall.toSpanStyle().merge(SpanStyle(color = colors.muted))) {
                                    append(metric.unit)
                                }
                            }
                        },
                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"), color = colors.ink,
                    )
                } else {
                    val waiting = usesMetricPlaceholder(metric.source, state, actual)
                    val placeholder = if (waiting) "—" else emptyLabel
                    Text(placeholder, Modifier.align(Alignment.CenterStart),
                        style = if (waiting) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                        color = if (waiting) colors.muted else colors.ink)
                }
            }
        }
        if (target != null) {
            // LK-81: the meter fills from empty the first time this day is shown in the session (400ms,
            // decelerate); after that it moves from its old value to the new one, and an unchanged value stays.
            val share = ((actual ?: 0.0) / target).toFloat().coerceIn(0f, 1f)
            val fill = rememberMeterFill(metric.name + ":" + point.date, share)
            LinearProgressIndicator(
                progress = { fill.value },
                modifier = Modifier.fillMaxWidth().padding(vertical = AhaarlySpacing.xxs).height(5.dp).clearAndSetSemantics {},
                color = metric.chartColor(), trackColor = colors.border,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp, drawStopIndicator = {},
            )
            val note = "of ${Numbers.withUnit(target.toDouble(), metric.unit)}" +
                (actual?.let { " · " + metric.difference(it, target).replace(" remaining", " left") } ?: "")
            val autoLabel = autoTarget.autoLabel
            if (autoLabel != null) {
                // CG-16: the target line is followed by Auto, which opens How today's goal is set.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), itemVerticalAlignment = Alignment.CenterVertically) {
                    DashboardNote(note)
                    TextButton(onClick = onAuto, modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = AhaarlySpacing.s, vertical = AhaarlySpacing.xs)) {
                        Text("Auto", Modifier.clearAndSetSemantics {
                            contentDescription = autoLabel
                        })
                    }
                }
            } else DashboardNote(note)
        } else if (autoTarget.pending) {
            // CG-09a: a placeholder of the same size until the first attempt finishes, never a flash of Set target.
            Box(Modifier.heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = "Working out today's ${autoTarget.name}" },
                contentAlignment = Alignment.CenterStart) { DashboardNote("—") }
        } else if (autoTarget.needsDetails) {
            // CG-10: Add your details takes the place of Set target and opens Daily targets (PR-19).
            TextButton(onClick = openProfile, contentPadding = PaddingValues(horizontal = AhaarlySpacing.xs, vertical = AhaarlySpacing.s)) {
                Icon(painterResource(AppIcons.add), null, Modifier.size(16.dp))
                Spacer(Modifier.width(AhaarlySpacing.xs))
                Text("Add your details", Modifier.clearAndSetSemantics {
                    contentDescription = "Add your details for the automatic ${autoTarget.name}"
                })
            }
        } else {
            TextButton(onClick = openProfile, contentPadding = PaddingValues(horizontal = AhaarlySpacing.xs, vertical = AhaarlySpacing.s)) {
                Icon(painterResource(AppIcons.add), null, Modifier.size(16.dp))
                Spacer(Modifier.width(AhaarlySpacing.xs))
                Text("Set target", Modifier.clearAndSetSemantics {
                    contentDescription = "Set ${metric.label.lowercase()} target"
                })
            }
        }
    }
}

@Composable
internal fun DashboardValueRow(label: String, value: ReportedNutrient, unit: String, index: Int) {
    val colors = LocalAhaarlyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        BetweenRowsDivider(index)
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), modifier = Modifier.fillMaxWidth()) {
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
internal fun DashboardNote(text: String, modifier: Modifier = Modifier, textAlign: androidx.compose.ui.text.style.TextAlign? = null) {
    Text(text, modifier, color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.bodySmall, textAlign = textAlign)
}

@Composable
internal fun DashboardMetric.chartColor(): Color {
    val colors = LocalAhaarlyColors.current
    return when (this) {
        DashboardMetric.CALORIES, DashboardMetric.STEPS -> colors.accent
        DashboardMetric.PROTEIN -> colors.series3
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
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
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

/** LK-81: which day and metric meters have filled in this session; process memory only. */
internal object DashboardFills {
    private val seen = mutableSetOf<String>()

    /** True only the first time [key] is shown in this session. */
    @Synchronized fun firstView(key: String): Boolean = seen.add(key)
}

/** LK-81: the share a meter starts from: empty on a first view, otherwise where it already is. */
internal fun meterStart(firstView: Boolean, share: Float, motion: Boolean): Float = if (firstView && motion) 0f else share

@androidx.compose.runtime.Composable
private fun rememberMeterFill(key: String, share: Float): androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val motion = com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled()
    val fill = androidx.compose.runtime.remember(key) {
        androidx.compose.animation.core.Animatable(meterStart(DashboardFills.firstView(key), share, motion))
    }
    androidx.compose.runtime.LaunchedEffect(key, share, motion) {
        if (fill.value == share) return@LaunchedEffect
        if (motion) fill.animateTo(share, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.PAGE))
        else fill.snapTo(share)
    }
    return fill
}

/** CG-16: How today's goal is set: the CG-14 breakdown, the CG-15 wording and Change in Daily targets (PR-19). */
@Composable
internal fun CalorieGoalSheet(goal: AutomaticGoal, onDismiss: () -> Unit, openDailyTargets: () -> Unit) {
    com.piyushdoorwar.ahaarly.ui.components.ActionSheet(onDismiss = onDismiss, title = "How today's goal is set") {
        Column(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            Text(com.piyushdoorwar.ahaarly.core.goal.CalorieGoal.todayText(goal), style = MaterialTheme.typography.titleMedium,
                color = LocalAhaarlyColors.current.ink)
            com.piyushdoorwar.ahaarly.ui.components.CalorieGoalBreakdown(goal)
            TextButton(onClick = openDailyTargets, modifier = Modifier.heightIn(min = 48.dp)) { Text("Change in Daily targets") }
        }
    }
}

/** PT-17: How today's protein target is set: the PT-15 lines, the PT-16 wording and Change in Daily targets. */
@Composable
internal fun ProteinTargetSheet(target: AutomaticProtein, onDismiss: () -> Unit, openDailyTargets: () -> Unit) {
    com.piyushdoorwar.ahaarly.ui.components.ActionSheet(onDismiss = onDismiss, title = "How today's protein target is set") {
        Column(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            com.piyushdoorwar.ahaarly.ui.components.ProteinBreakdown(target)
            TextButton(onClick = openDailyTargets, modifier = Modifier.heightIn(min = 48.dp)) { Text("Change in Daily targets") }
        }
    }
}
