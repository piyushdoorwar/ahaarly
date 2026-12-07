package com.piyushdoorwar.ahaarly.ui.dashboard

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.MetricDay
import com.piyushdoorwar.ahaarly.core.dashboard.dashboardDates
import com.piyushdoorwar.ahaarly.core.dashboard.sumNutrients
import com.piyushdoorwar.ahaarly.core.dashboard.weeklyInsight
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.foods.SectionHeader
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private enum class Period { TODAY, WEEK }
private enum class Metric {
    CALORIES, PROTEIN, FLUIDS, STEPS;

    val label get() = name.lowercase().replaceFirstChar(Char::uppercase)
    val unit get() = when (this) {
        CALORIES -> "kcal"
        PROTEIN -> "g"
        FLUIDS -> "mL"
        STEPS -> "steps"
    }
    val source get() = when (this) {
        CALORIES, PROTEIN -> DashboardSource.NUTRITION
        FLUIDS -> DashboardSource.HYDRATION
        STEPS -> DashboardSource.STEPS
    }
}
private val dashboardDate = DateTimeFormatter.ofPattern("EEE, d MMM")
private val shortDate = DateTimeFormatter.ofPattern("d MMM")

@Composable
internal fun DashboardScreen(
    vm: DashboardViewModel, onBack: () -> Unit, openProfile: () -> Unit, openFoodLog: (LocalDate) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    val sourceChoices = settings?.dashboardSources.orEmpty()
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    var today by remember { mutableStateOf(DayBoundary.dayOf(Instant.now(), zone)) }
    val dates = remember(today) { dashboardDates(today) }
    val meals by remember(today) { vm.meals(dates.first(), today) }.collectAsStateWithLifecycle(emptyList())
    val drinks by remember(today) { vm.drinks(dates.first(), today) }.collectAsStateWithLifecycle(emptyList())
    var period by rememberSaveable { mutableStateOf(Period.TODAY) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var detail by rememberSaveable { mutableStateOf<DashboardSource?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val selectedDay = selected?.let(LocalDate::parse)?.takeIf { it in dates } ?: today
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, sourceChoices, revision) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = Instant.now()
                zone = ZoneId.systemDefault()
                today = DayBoundary.dayOf(now, zone)
                vm.refresh(sourceChoices, today, zone, now)
                delay(60_000 - System.currentTimeMillis() % 60_000)
            }
        }
    }
    var pendingSource by rememberSaveable { mutableStateOf<DashboardSource?>(null) }
    val launcher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { granted ->
        pendingSource?.let { vm.setSource(it, vm.gateway.dashboardPermission(it) in granted) }
        pendingSource = null
        revision++
    }
    fun connect(source: DashboardSource) {
        pendingSource = source
        launcher.launch(setOf(vm.gateway.dashboardPermission(source)))
    }

    val days = remember(dates, meals, health.nutrition) {
        dates.associateWith { date ->
            val localMeals = meals.filter { it.date == date.toString() && it.isLogged() }
            val externalMeals = health.nutrition.filter { it.date == date }
            sumNutrients(localMeals.map { it.foodItem().allValues() } + externalMeals.map { it.nutrients })
        }
    }
    val localDrinks = drinks.filter { it.date == selectedDay.toString() }
    val externalDrinks = health.drinks.filter { it.date == selectedDay }
    val metrics = Metric.entries.associateWith { metric ->
        dates.map { day ->
            val targets = settings?.dashboard?.targetsOn(day)
            val nutrients = days.getValue(day)
            when (metric) {
                Metric.CALORIES -> MetricDay(day, nutrients["kcal"]?.amount, targets?.calories)
                Metric.PROTEIN -> MetricDay(day, nutrients["protein_g"]?.amount, targets?.protein)
                Metric.FLUIDS -> {
                    val amounts = drinks.filter { it.date == day.toString() && it.isLoggedDrink() }.map { it.volumeMl } +
                        health.drinks.filter { it.date == day }.map { it.volume }
                    MetricDay(day, amounts.takeIf { it.isNotEmpty() }?.sum(), targets?.fluids)
                }
                Metric.STEPS -> MetricDay(day, health.steps[day]?.toDouble(), targets?.steps)
            }
        }
    }
    val goBack: () -> Unit = { if (detail != null) detail = null else onBack() }
    BackHandler(detail != null, onBack = goBack)
    if (detail == DashboardSource.HYDRATION) {
        DrinkLogScreen(vm, selectedDay, today, zone, localDrinks, externalDrinks, settings,
            health.statuses[DashboardSource.HYDRATION], goBack, { connect(DashboardSource.HYDRATION) }, { revision++ })
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader(if (detail == DashboardSource.NUTRITION) "Nutrition" else "Dashboard", goBack)
        LazyColumn(
            Modifier.fillMaxWidth().widthIn(max = ScreenContentWidth),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (detail == DashboardSource.NUTRITION) {
                item {
                    DashboardCard(selectedDay.format(dashboardDate)) {
                        val nutrients = days.getValue(selectedDay)
                        if (nutrients.isEmpty()) Text("No nutrition values logged")
                        NutrientCatalog.all.forEach { nutrient ->
                            nutrients[nutrient.key]?.let { value ->
                                Text("${nutrient.label}: ${displayAmount(value.amount)} ${nutrient.unit.symbol}" +
                                    if (value.isPartial) " logged" else "")
                            }
                        }
                        TextButton(onClick = { openFoodLog(selectedDay) }) { Text("Open food log") }
                    }
                }
                item {
                    DashboardCard("Sources") {
                        val count = meals.count { it.date == selectedDay.toString() && it.isLogged() }
                        if (count > 0) Text("Ahaarly · $count entries")
                        health.nutrition.filter { it.date == selectedDay }.forEach {
                            Text("${it.label} · ${it.source} · ${it.time.atZone(zone).toLocalTime().format(drinkClock)}")
                        }
                        SourceMessage(DashboardSource.NUTRITION, health.statuses[DashboardSource.NUTRITION],
                            { connect(DashboardSource.NUTRITION) }, { revision++ })
                    }
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(period == Period.TODAY, { period = Period.TODAY; selected = null }, { Text("Today") })
                        FilterChip(period == Period.WEEK, { period = Period.WEEK }, { Text("Last 7 days") })
                    }
                    Text(if (period == Period.TODAY) today.format(dashboardDate)
                    else "${dates.first().format(shortDate)} – ${today.format(shortDate)}",
                        color = LocalAhaarlyColors.current.muted)
                }
                if (period == Period.WEEK) {
                    Metric.entries.forEach { metric ->
                        item(key = metric.name) {
                            val points = metrics.getValue(metric)
                            WeeklyCard(metric, points, selectedDay, today, { selected = it.toString() }) {
                                when (metric.source) {
                                    DashboardSource.NUTRITION -> TextButton(onClick = { detail = metric.source }) { Text("View nutrition") }
                                    DashboardSource.HYDRATION -> TextButton(onClick = { detail = metric.source }) { Text("View drinks") }
                                    DashboardSource.STEPS -> Unit
                                }
                                SourceMessage(metric.source, health.statuses[metric.source],
                                    { connect(metric.source) }, { revision++ })
                            }
                        }
                    }
                } else {
                    item {
                        DashboardCard("Nutrition") {
                            val nutrients = days.getValue(today)
                            if (nutrients.isEmpty()) Text("No food logged")
                            TodayMetric(Metric.CALORIES, metrics.getValue(Metric.CALORIES).last(), openProfile)
                            TodayMetric(Metric.PROTEIN, metrics.getValue(Metric.PROTEIN).last(), openProfile)
                            listOf("carbs_g", "fat_g", "fiber_g").forEach { key ->
                                val nutrient = requireNotNull(NutrientCatalog[key])
                                val value = nutrients[key]
                                if (value != null) Text("${nutrient.label} · ${displayAmount(value.amount)} g" +
                                    if (value.isPartial) " logged" else "")
                                else if (key == "fiber_g" && nutrients.isNotEmpty()) Text("No fiber values logged")
                            }
                            TextButton(onClick = { detail = DashboardSource.NUTRITION }) { Text("View nutrition") }
                            SourceMessage(DashboardSource.NUTRITION, health.statuses[DashboardSource.NUTRITION],
                                { connect(DashboardSource.NUTRITION) }, { revision++ })
                        }
                    }
                    item {
                        DashboardCard("Hydration") {
                            val point = metrics.getValue(Metric.FLUIDS).last()
                            if (point.actual == null) Text("No drinks logged")
                            TodayMetric(Metric.FLUIDS, point, openProfile)
                            val water = localDrinks.filter { it.isLoggedDrink() && it.plainWater }.sumOf { it.volumeMl }
                            if (point.actual != null) Text("${displayAmount(water)} mL plain water logged in Ahaarly")
                            DrinkQuickAdd(vm, today, today, zone, settings)
                            TextButton(onClick = { detail = DashboardSource.HYDRATION }) { Text("View drinks") }
                            SourceMessage(DashboardSource.HYDRATION, health.statuses[DashboardSource.HYDRATION],
                                { connect(DashboardSource.HYDRATION) }, { revision++ })
                        }
                    }
                    item {
                        DashboardCard("Activity") {
                            val point = metrics.getValue(Metric.STEPS).last()
                            TodayMetric(Metric.STEPS, point, openProfile)
                            if (point.actual == null && health.statuses[DashboardSource.STEPS] == SourceStatus.READY) Text("No step data")
                            SourceMessage(DashboardSource.STEPS, health.statuses[DashboardSource.STEPS],
                                { connect(DashboardSource.STEPS) }, { revision++ })
                        }
                    }
                }
                action.error?.let { item { Text(it, color = LocalAhaarlyColors.current.warning) } }
            }
        }
    }
}

@Composable
internal fun DashboardCard(title: String, content: @Composable () -> Unit) {
    val shape = MaterialTheme.shapes.large
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth().background(colors.surface, shape).border(1.dp, colors.border, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun TodayMetric(metric: Metric, point: MetricDay, openProfile: () -> Unit) {
    val actual = point.actual
    val target = point.target
    Text("${metric.label} · ${metricValue(metric, point)}", style = MaterialTheme.typography.titleSmall)
    if (actual != null && target != null) {
        LinearProgressIndicator(progress = { (actual / target).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
        Text(difference(metric, actual, target))
    }
    if (target == null) TextButton(onClick = openProfile) { Text("Set ${metric.label.lowercase()} target") }
}

private fun metricValue(metric: Metric, point: MetricDay): String = when {
    point.actual == null && point.target == null -> "No data"
    point.actual == null -> "No data · Target ${point.target} ${metric.unit}"
    point.target == null -> "${displayAmount(point.actual)} ${metric.unit}"
    else -> "${displayAmount(point.actual)} / ${point.target} ${metric.unit}"
}

private fun difference(metric: Metric, actual: Double, target: Int): String = when {
    actual >= target && metric != Metric.CALORIES -> "Target reached"
    actual > target -> "${displayAmount(actual - target)} ${metric.unit} above target"
    actual == target.toDouble() -> "At target"
    else -> "${displayAmount(target - actual)} ${metric.unit} remaining"
}

@Composable
private fun WeeklyCard(
    metric: Metric, points: List<MetricDay>, date: LocalDate, today: LocalDate,
    select: (LocalDate) -> Unit, actions: @Composable () -> Unit,
) {
    val insight = weeklyInsight(points, today)
    val colors = LocalAhaarlyColors.current
    val max = points.maxOf { maxOf(it.actual ?: 0.0, it.target?.toDouble() ?: 0.0) }.coerceAtLeast(1.0)
    DashboardCard(metric.label) {
        insight.average?.let {
            val average = it.toBigDecimal().setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            Text("$average ${metric.unit} per day across ${insight.dataDays} of 6 completed days")
        }
        if (insight.targetDays > 0 && metric != Metric.CALORIES) {
            Text("Target reached on ${insight.reachedDays} of ${insight.targetDays} days with a target and data")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            points.forEach { point ->
                Box(Modifier.weight(1f).height(62.dp).clickable(onClickLabel = point.date.format(dashboardDate)) {
                    select(point.date)
                }, contentAlignment = Alignment.BottomCenter) {
                    point.actual?.let {
                        Box(Modifier.fillMaxWidth().fillMaxHeight((it / max).toFloat().coerceIn(0.025f, 1f))
                            .background(if (point.date == date) colors.accent else colors.accent.copy(alpha = 0.45f)))
                    }
                    point.target?.let {
                        val offset = ((1.0 - it / max) * 61).dp
                        Box(Modifier.align(Alignment.TopCenter).padding(top = offset).height(1.dp)
                            .fillMaxWidth().background(colors.ink))
                    }
                }
            }
        }
        points.forEach { point ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { select(point.date) }.padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (point.date == today) "Today · So far" else point.date.format(dashboardDate),
                    Modifier.weight(1f), color = if (point.date == date) colors.accent else colors.ink)
                Text(metricValue(metric, point), Modifier.weight(1f))
            }
        }
        val selected = points.first { it.date == date }
        if (selected.actual != null && selected.target != null) {
            Text("${date.format(dashboardDate)} · ${difference(metric, selected.actual, selected.target)}")
        } else if (selected.target == null) {
            Text("${date.format(dashboardDate)} · No target recorded")
        }
        actions()
    }
}

@Composable
internal fun SourceMessage(source: DashboardSource, state: SourceStatus?, connect: () -> Unit, retry: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    when (state) {
        null, SourceStatus.DISABLED -> TextButton(onClick = connect) {
            Text(if (source == DashboardSource.STEPS) "Connect steps" else "Connect ${source.label.lowercase()}")
        }
        SourceStatus.REVOKED -> {
            Text("${source.label} access was removed.", color = colors.muted)
            TextButton(onClick = connect) { Text("Reconnect") }
        }
        SourceStatus.UNAVAILABLE -> Text("Health Connect unavailable", color = colors.muted)
        SourceStatus.LOADING -> Text("Reading ${source.label.lowercase()}…", color = colors.muted)
        SourceStatus.FAILED -> {
            Text("Couldn't read ${source.label.lowercase()}.", color = colors.warning)
            TextButton(onClick = retry) { Text("Retry") }
        }
        SourceStatus.READY -> Text(source.label, color = colors.muted, style = MaterialTheme.typography.bodySmall)
    }
}
