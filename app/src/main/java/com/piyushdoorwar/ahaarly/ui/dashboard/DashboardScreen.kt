package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
import com.piyushdoorwar.ahaarly.ui.components.growsIntoPage

import com.piyushdoorwar.ahaarly.ui.components.ScreenFade
import com.piyushdoorwar.ahaarly.ui.components.edgeBounce
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.MetricDay
import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.dashboardDates
import com.piyushdoorwar.ahaarly.core.dashboard.dashboardSourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.sumNutrients
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.components.PinnedPageBar
import com.piyushdoorwar.ahaarly.ui.components.pageBand
import com.piyushdoorwar.ahaarly.ui.foods.SectionHeader
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class DashboardPeriod(val label: String) {
    TODAY("Today"),
    WEEK("Last 7 days"),
}

/** DH-27, LK-33: Today and Last 7 days share one 24dp rhythm between the selector and every card. */
internal fun dashboardSectionSpacing(detail: DashboardSource?, period: DashboardPeriod) = AhaarlySpacing.xl

/** DH-27: the band and the period selector read as one block, 12dp apart, as on Food log. */
internal val DashboardBandToSelectorGap = AhaarlySpacing.m

internal enum class DashboardMetric(val label: String, val unit: String, val source: DashboardSource) {
    CALORIES("Calories", "kcal", DashboardSource.NUTRITION),
    PROTEIN("Protein", "g", DashboardSource.NUTRITION),
    FLUIDS("Fluids", "mL", DashboardSource.HYDRATION),
    STEPS("Steps", "steps", DashboardSource.STEPS),
}

internal val dashboardDate: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM")

@Composable
internal fun DashboardScreen(
    vm: DashboardViewModel, openProfile: () -> Unit, // opens Daily targets on the Dashboard tab (PR-19)
    openFoodLog: (LocalDate) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val action by vm.action.collectAsStateWithLifecycle()
    val goalAttempted by vm.goalAttempted.collectAsStateWithLifecycle()
    val goalReadings by vm.goalReadings.collectAsStateWithLifecycle()
    val sourceChoices = settings?.dashboardSources
    val connection by vm.connection.collectAsStateWithLifecycle()
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    var today by remember { mutableStateOf(DayBoundary.dayOf(Instant.now(), zone)) }
    val dates = remember(today) { dashboardDates(today) }
    val meals by remember(today) { vm.meals(dates.first(), today) }.collectAsStateWithLifecycle(emptyList())
    val drinks by remember(today) { vm.drinks(dates.first(), today) }.collectAsStateWithLifecycle(emptyList())
    var period by rememberSaveable { mutableStateOf(DashboardPeriod.TODAY) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var detail by rememberSaveable { mutableStateOf<DashboardSource?>(null) }
    val todayList = rememberLazyListState()
    val weekList = rememberLazyListState()
    var revision by remember { mutableIntStateOf(0) }
    val selectedDay = selected?.let(LocalDate::parse)?.takeIf { it in dates } ?: today
    val nutritionList = key(selectedDay) { rememberLazyListState() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(revision) { vm.checkConnection() }
    LaunchedEffect(lifecycle, sourceChoices, connection, revision) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = Instant.now()
                zone = ZoneId.systemDefault()
                today = DayBoundary.dayOf(now, zone)
                vm.refresh(sourceChoices, connection, today, zone, now)
                delay(60_000 - System.currentTimeMillis() % 60_000)
            }
        }
    }
    var pendingSource by rememberSaveable { mutableStateOf<DashboardSource?>(null) }
    var goalSheet by rememberSaveable { mutableStateOf(false) }
    var proteinSheet by rememberSaveable { mutableStateOf(false) }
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
    // CG-16: with Automatic on, today's calorie target is today's worked-out goal; earlier days keep their history.
    val automaticCalories = settings?.aboutMe?.automaticCalories == true
    val todayGoal = settings?.automaticGoalFor(today)
    // PT-17: the same for protein, with its own choice.
    val automaticProtein = settings?.aboutMe?.automaticProtein == true
    val todayProtein = settings?.automaticProteinFor(today)
    val metrics = remember(dates, settings?.dashboard, days, drinks, health.drinks, health.steps, automaticCalories, todayGoal,
        automaticProtein, todayProtein) {
        DashboardMetric.entries.associateWith { metric ->
            dates.map { day ->
                val targets = settings?.dashboard?.targetsOn(day)
                val nutrients = days.getValue(day)
                when (metric) {
                    DashboardMetric.CALORIES -> if (automaticCalories && day == today) {
                        MetricDay(day, nutrients["kcal"]?.amount, todayGoal?.calories, targetAutomatic = todayGoal != null)
                    } else MetricDay(day, nutrients["kcal"]?.amount, targets?.calories, targets?.caloriesAutomatic == true)
                    DashboardMetric.PROTEIN -> if (automaticProtein && day == today) {
                        MetricDay(day, nutrients["protein_g"]?.amount, todayProtein?.grams, targetAutomatic = todayProtein != null)
                    } else MetricDay(day, nutrients["protein_g"]?.amount, targets?.protein, targets?.proteinAutomatic == true)
                    DashboardMetric.FLUIDS -> {
                        val amounts = drinks.filter { it.date == day.toString() && it.isLoggedDrink() }.map { it.volumeMl } +
                            health.drinks.filter { it.date == day }.map { it.volume }
                        MetricDay(day, amounts.takeIf { it.isNotEmpty() }?.sum(), targets?.fluids)
                    }
                    DashboardMetric.STEPS -> MetricDay(day, health.steps[day]?.toDouble(), targets?.steps)
                }
            }
        }
    }
    // CG-16: How today's goal is set, with the breakdown and a way to Daily targets.
    val sheetGoal = todayGoal.takeIf { goalSheet && automaticCalories }
    if (sheetGoal != null) {
        CalorieGoalSheet(sheetGoal, onDismiss = { goalSheet = false }, openDailyTargets = { goalSheet = false; openProfile() })
    }
    val sheetProtein = todayProtein.takeIf { proteinSheet && automaticProtein }
    if (sheetProtein != null) {
        ProteinTargetSheet(sheetProtein, onDismiss = { proteinSheet = false },
            openDailyTargets = { proteinSheet = false; openProfile() })
    }
    // NV-08: the Dashboard tab is a destination with no Back arrow; Back only closes a detail view.
    val goBack: () -> Unit = { detail = null }
    BackHandler(detail != null, onBack = goBack)
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(action.error, detail) {
        val error = action.error
        if (error != null && detail == null) snackbar.showSnackbar(error)
    }
    var lastStepFeedback by remember { mutableStateOf(-1L) }
    LaunchedEffect(health.stepsRefreshGeneration, health.stepsRefreshError, health.stepsRefreshNotice) {
        val feedback = health.stepsRefreshError ?: health.stepsRefreshNotice
        if (feedback != null && lastStepFeedback != health.stepsRefreshGeneration) {
            lastStepFeedback = health.stepsRefreshGeneration
            snackbar.showSnackbar(feedback)
        }
    }
    val scope = rememberCoroutineScope()
    val connectionIcon: @Composable (DashboardSource) -> Unit = { source ->
        DashboardSourceIcon(source, health.statuses[source], { connect(source) }, { revision++ }) {
            scope.launch {
                snackbar.showSnackbar(if (connection?.needsUpdate == true)
                    "Install or update Health Connect to use this source."
                else "Health Connect is unavailable on this device.")
            }
        }
    }
    fun openDetail(source: DashboardSource) { detail = source }
    ScreenFade(detail) { detail, _ ->
    if (detail == DashboardSource.HYDRATION) {
        // LK-75: the drink log grows out of the Drinks card.
        Box(Modifier.fillMaxSize().growsIntoPage("dashboard:hydration")) {
            DrinkLogScreen(vm, selectedDay, today, zone, localDrinks, externalDrinks, settings,
                health.statuses[DashboardSource.HYDRATION], goBack, { connect(DashboardSource.HYDRATION) }, { revision++ })
        }
        return@ScreenFade
    }
    val list = when {
        detail == DashboardSource.NUTRITION -> nutritionList
        period == DashboardPeriod.WEEK -> weekList
        else -> todayList
    }
    Box(Modifier.fillMaxSize().then(if (detail == DashboardSource.NUTRITION) Modifier.growsIntoPage("dashboard:nutrition") else Modifier)
        .safeDrawingPadding()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (detail == DashboardSource.NUTRITION) SectionHeader("Nutrition", goBack)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().edgeBounce(),
                    state = list,
                    contentPadding = PaddingValues(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = AhaarlySpacing.xl),
                    // DH-27: on the overview the gaps are explicit spacer items (12dp band to selector, then 24dp), because
                    // one uniform gap cannot give the selector a tighter gap above it without leaving its own bounds.
                    verticalArrangement = Arrangement.spacedBy(if (detail == null) 0.dp else dashboardSectionSpacing(detail, period)),
                ) {
                    if (detail == null) {
                        // PR-19: opens Daily targets on this tab; the Dashboard never edits a target itself.
                        pageBand("Dashboard", "Nutrition, hydration and activity", null) {
                            if (period == DashboardPeriod.TODAY) {
                                TooltipIconButton(AppIcons.goals, "Daily targets", onClick = openProfile)
                            }
                        }
                        item(key = "band-gap") { Spacer(Modifier.height(DashboardBandToSelectorGap)) }
                        item(key = "period") {
                            DashboardPeriodPicker(period) {
                                period = it
                                if (it == DashboardPeriod.TODAY) selected = null
                            }
                        }
                    }
                    if (detail == DashboardSource.NUTRITION) {
                        item(key = "nutrients") {
                            DashboardCard(selectedDay.format(dashboardDate)) {
                                DashboardOutlineAction(AppIcons.foodLog, "Open food log") { openFoodLog(selectedDay) }
                                val nutrients = days.getValue(selectedDay)
                                if (nutrients.isEmpty()) DashboardNote("No nutrition values logged")
                                NutrientCatalog.all.filter { it.key in nutrients }.forEachIndexed { index, nutrient ->
                                    nutrients[nutrient.key]?.let { value ->
                                        DashboardValueRow(nutrient.label, value, nutrient.unit.symbol, index)
                                    }
                                }
                            }
                        }
                        item(key = "nutrition-sources") {
                            DashboardCard("Sources") {
                                val count = meals.count { it.date == selectedDay.toString() && it.isLogged() }
                                if (count > 0) Text("Ahaarly · $count ${if (count == 1) "entry" else "entries"}")
                                health.nutrition.filter { it.date == selectedDay }.forEach {
                                    Column {
                                        Text(it.label, style = MaterialTheme.typography.titleSmall)
                                        DashboardNote("${it.source} · ${it.time.atZone(zone).toLocalTime().format(drinkClock)}")
                                    }
                                }
                                SourceMessage(DashboardSource.NUTRITION, health.statuses[DashboardSource.NUTRITION],
                                    { connect(DashboardSource.NUTRITION) }, { revision++ }, showConnected = true)
                            }
                        }
                    } else if (period == DashboardPeriod.WEEK) {
                        DashboardMetric.entries.forEach { metric ->
                            item(key = "gap-${metric.name}") { Spacer(Modifier.height(dashboardSectionSpacing(null, period))) }
                            item(key = metric.name) {
                                val viewLabel = when (metric.source) {
                                    DashboardSource.NUTRITION -> "View nutrition"
                                    DashboardSource.HYDRATION -> "View drinks"
                                    DashboardSource.STEPS -> null
                                }
                                WeeklyCard(metric, metrics.getValue(metric), selectedDay, today, { selected = it.toString() },
                                    state = health.statuses[metric.source] ?: SourceStatus.UNCHECKED,
                                    headerActions = {
                                        connectionIcon(metric.source)
                                        // DH-25: the food log is a header icon, not a button in the card.
                                        if (metric.source == DashboardSource.NUTRITION) {
                                            TooltipIconButton(AppIcons.foodLog, "Open food log for ${selectedDay.format(dashboardDate)}",
                                                LocalAhaarlyColors.current.muted) { openFoodLog(selectedDay) }
                                        }
                                        if (viewLabel != null) {
                                            TooltipIconButton(AppIcons.next, viewLabel, LocalAhaarlyColors.current.muted) { openDetail(metric.source) }
                                        }
                                    })
                            }
                        }
                    } else {
                        item(key = "gap-nutrition") { Spacer(Modifier.height(dashboardSectionSpacing(null, period))) }
                        item(key = "nutrition") {
                            val status = health.statuses[DashboardSource.NUTRITION] ?: SourceStatus.UNCHECKED
                            Box(Modifier.growsIntoPage("dashboard:nutrition")) { // LK-75
                            // CG-09a, CG-10, CG-16: the Auto button, a placeholder until the first attempt, Add your details.
                            val readFailed = goalReadings?.let { it.day == today && it.failed } == true
                            val goalState = AutoTargetState(
                                autoLabel = todayGoal.takeIf { automaticCalories }?.let(CalorieGoal::autoButtonLabel),
                                pending = automaticCalories && todayGoal == null && goalAttempted != today,
                                needsDetails = automaticCalories && todayGoal == null && goalAttempted == today,
                                readFailed = automaticCalories && readFailed,
                            )
                            val proteinState = AutoTargetState(
                                autoLabel = todayProtein.takeIf { automaticProtein }?.let(ProteinGoal::autoButtonLabel),
                                pending = automaticProtein && todayProtein == null && goalAttempted != today,
                                needsDetails = automaticProtein && todayProtein == null && goalAttempted == today,
                                readFailed = automaticProtein && readFailed,
                                name = "protein target",
                            )
                            NutritionCard(days.getValue(today), metrics.getValue(DashboardMetric.CALORIES).last(),
                                metrics.getValue(DashboardMetric.PROTEIN).last(), status, openProfile,
                                onDetails = { openDetail(DashboardSource.NUTRITION) }, calorieTarget = goalState,
                                onAuto = { goalSheet = true }, onRetryGoal = vm::retryCalorieGoal,
                                proteinTarget = proteinState, onProteinAuto = { proteinSheet = true }) {
                                connectionIcon(DashboardSource.NUTRITION)
                            }
                            }
                        }
                        item(key = "gap-hydration") { Spacer(Modifier.height(dashboardSectionSpacing(null, period))) }
                        item(key = "hydration") {
                            val point = metrics.getValue(DashboardMetric.FLUIDS).last()
                            val status = health.statuses[DashboardSource.HYDRATION] ?: SourceStatus.UNCHECKED
                            Box(Modifier.growsIntoPage("dashboard:hydration")) { // LK-75
                            HydrationCard(point, status, openProfile, onDetails = { openDetail(DashboardSource.HYDRATION) },
                                addDrink = { DrinkQuickAdd(vm, today, today, zone, settings, iconOnly = true, openOnRequest = true) }) {
                                connectionIcon(DashboardSource.HYDRATION)
                            }
                            }
                        }
                        item(key = "gap-activity") { Spacer(Modifier.height(dashboardSectionSpacing(null, period))) }
                        item(key = "activity") {
                            val status = health.statuses[DashboardSource.STEPS] ?: SourceStatus.UNCHECKED
                            ActivityCard(metrics.getValue(DashboardMetric.STEPS).last(), status, openProfile,
                                refreshing = health.stepsRefreshing,
                                canRefresh = dashboardSourceStatus(DashboardSource.STEPS, sourceChoices, connection) == SourceStatus.LOADING &&
                                    status in setOf(SourceStatus.READY, SourceStatus.FAILED),
                                onRefresh = {
                                    val now = Instant.now()
                                    val currentZone = ZoneId.systemDefault()
                                    val currentDay = DayBoundary.dayOf(now, currentZone)
                                    zone = currentZone
                                    today = currentDay
                                    scope.launch { vm.refreshTodaySteps(currentDay, currentZone, now) }
                                }) {
                                connectionIcon(DashboardSource.STEPS)
                            }
                        }
                    }
                }
                if (detail != DashboardSource.NUTRITION) PinnedPageBar("Dashboard", list, if (detail == null) null else goBack, modifier = Modifier.align(Alignment.TopCenter))
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    }
}
