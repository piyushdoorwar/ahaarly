package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.AppMessage
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import android.app.Application
import android.os.SystemClock
import com.piyushdoorwar.ahaarly.ui.components.refreshProgressRemainingMillis
import kotlinx.coroutines.delay
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardConnection
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.ExternalRecord
import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.dashboardDates
import com.piyushdoorwar.ahaarly.core.dashboard.dashboardSourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.otherRecords
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DRINK_LOCAL
import com.piyushdoorwar.ahaarly.data.db.DRINK_PENDING
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway.Availability
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class ExternalNutrition(
    val date: LocalDate, val time: Instant, val source: String, val label: String, val nutrients: Map<String, Double>,
)

internal data class ExternalDrink(val date: LocalDate, val time: Instant, val source: String, val volume: Double)

internal data class DashboardHealth(
    val statuses: Map<DashboardSource, SourceStatus> = emptyMap(),
    val nutrition: List<ExternalNutrition> = emptyList(),
    val drinks: List<ExternalDrink> = emptyList(),
    val steps: Map<LocalDate, Long?> = emptyMap(),
    val stepsRefreshing: Boolean = false,
    val stepsRefreshError: String? = null,
    val stepsRefreshNotice: String? = null,
    val stepsRefreshGeneration: Long = 0,
)

/** DH-46: where a new drink's turn goes; a null [chat] is the default chat of the drink's food day. */
internal data class DrinkTurnTarget(val chat: String?, val daily: LocalDate?, val chosenTime: LocalTime?)

internal const val DRINKS_WAIT = "drinks"

internal data class DrinkAction(val busy: Boolean = false, val error: String? = null,
    val savingLocally: Boolean = false, val locallySaved: Boolean = false, val checkingExisting: Boolean = false) {
    val status: String? get() = when {
        savingLocally -> "Saving drink…"
        locallySaved && busy -> "Finishing drink update…"
        else -> null
    }

    fun afterLocalSave() = copy(savingLocally = false, locallySaved = true)
    fun failed(cause: Throwable? = null) = DrinkAction(error = if (locallySaved) "Drink saved. Couldn't finish the update; check the sync status."
        else StorageSpace.saveFailure(cause, "Couldn't update the drink log. Try again."))
}

internal class DashboardViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    val settings = container.settings.values.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val gateway = container.health
    private val connectionCheck = Mutex()
    private val _connection = MutableStateFlow<DashboardConnection?>(null)
    val connection = _connection.asStateFlow()
    private val _health = MutableStateFlow(DashboardHealth())
    private var lastRange: Pair<LocalDate, ZoneId>? = null
    private val _steps = MutableStateFlow(StepsReadState())
    val health = combine(_health, _steps) { health, steps ->
        health.copy(statuses = health.statuses + (DashboardSource.STEPS to steps.status),
            steps = steps.counts, stepsRefreshing = steps.manual, stepsRefreshError = steps.manualError,
            stepsRefreshNotice = steps.manualNotice, stepsRefreshGeneration = steps.generation)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DashboardHealth())
    private val _action = MutableStateFlow(DrinkAction())
    val action = _action.asStateFlow()
    /** CG-09a: the food day whose automatic goal attempt finished, and whether its read failed. */
    val goalAttempted = container.calorieGoal.attempted
    val goalReadings = container.calorieGoal.readings

    /** CG-09a: retry a failed read for the automatic goal; a successful read works the goal out again. */
    fun retryCalorieGoal() {
        viewModelScope.launch {
            try { container.calorieGoal.recomputeAfterEdit() } catch (error: CancellationException) { throw error } catch (_: Exception) { }
        }
    }


    fun meals(first: LocalDate, last: LocalDate) =
        container.database.dayDao().observeRange(first.toString(), last.toString())

    fun drinks(first: LocalDate, last: LocalDate) =
        combine(container.database.drinkDao().observeRange(first.toString(), last.toString()), container.drinks.waitingForUndo) { rows, waiting ->
            rows.filter { it.id !in waiting }
        }

    fun setSource(source: DashboardSource, enabled: Boolean) {
        viewModelScope.launch { container.settings.setDashboardSource(source, enabled) }
    }

    suspend fun checkConnection() = connectionCheck.withLock {
        _connection.value = withContext(Dispatchers.IO) {
            val availability = read { gateway.availability() }
            val granted = if (availability == Availability.AVAILABLE) read {
                val permissions = gateway.grantedPermissions()
                DashboardSource.entries.filter { gateway.dashboardPermission(it) in permissions }.toSet()
            } else null
            DashboardConnection(availability == null || availability == Availability.AVAILABLE, granted,
                needsUpdate = availability == Availability.NEEDS_UPDATE)
        }
    }

    suspend fun refresh(
        sources: Set<DashboardSource>?, connection: DashboardConnection?, today: LocalDate, zone: ZoneId, now: Instant,
    ) = withContext(Dispatchers.Main.immediate) {
        val dates = dashboardDates(today)
        val start = DayBoundary.startOf(dates.first(), zone).toInstant()
        val status = DashboardSource.entries.associateWith { dashboardSourceStatus(it, sources, connection) }
        val previous = _health.value
        val sameRange = lastRange == (today to zone)
        lastRange = today to zone
        fun keep(source: DashboardSource) = sameRange && status[source] == SourceStatus.LOADING &&
            previous.statuses[source] == SourceStatus.READY
        _health.value = DashboardHealth(
            status.mapValues { (source, state) -> if (keep(source)) SourceStatus.READY else state },
            previous.nutrition.takeIf { keep(DashboardSource.NUTRITION) }.orEmpty(),
            previous.drinks.takeIf { keep(DashboardSource.HYDRATION) }.orEmpty(),
        )
        val steps = async { refreshStepRange(StepsRange(today, zone), now, status.getValue(DashboardSource.STEPS), manual = false) }
        val meals = async(Dispatchers.IO) {
            if (status[DashboardSource.NUTRITION] != SourceStatus.LOADING) return@async null
            read {
                otherRecords(gateway.readRange(start, now).map {
                    val app = it.metadata.dataOrigin.packageName
                    ExternalRecord(app, it.metadata.id, ExternalNutrition(
                        DayBoundary.dayOf(it.startTime, zone), it.startTime,
                        gateway.sourceLabel(app), it.name?.takeIf(String::isNotBlank) ?: "Nutrition entry",
                        NutritionRecordMapper.readNutrients(it),
                    ))
                }, gateway.ownPackageName).filter { it.date in dates }
            }
        }
        val hydration = async(Dispatchers.IO) {
            if (status[DashboardSource.HYDRATION] != SourceStatus.LOADING) return@async null
            read {
                otherRecords(gateway.readHydration(start, now).map {
                    val app = it.metadata.dataOrigin.packageName
                    ExternalRecord(app, it.metadata.id, ExternalDrink(
                        DayBoundary.dayOf(it.startTime, zone), it.startTime,
                        gateway.sourceLabel(app), it.volume.inLiters * 1000,
                    ))
                }, gateway.ownPackageName).filter { it.date in dates }
            }
        }
        val externalMeals = meals.await()
        val externalDrinks = hydration.await()
        val success = mapOf(
            DashboardSource.NUTRITION to (externalMeals != null),
            DashboardSource.HYDRATION to (externalDrinks != null),
        )
        _health.value = DashboardHealth(status.filterKeys { it != DashboardSource.STEPS }.mapValues { (source, state) ->
            if (state != SourceStatus.LOADING) state
            else if (success.getValue(source)) SourceStatus.READY else SourceStatus.FAILED
        }, externalMeals.orEmpty(), externalDrinks.orEmpty())
        steps.await()
    }

    /** DH-20: do not wait on the nutrition/hydration requests, or trigger another one. */
    suspend fun refreshTodaySteps(today: LocalDate, zone: ZoneId, now: Instant) = withContext(Dispatchers.Main.immediate) {
        val access = dashboardSourceStatus(DashboardSource.STEPS, settings.value?.dashboardSources, connection.value)
        refreshStepRange(StepsRange(today, zone), now, access, manual = true)
    }

    private suspend fun refreshStepRange(range: StepsRange, now: Instant, access: SourceStatus, manual: Boolean) {
        val previous = _steps.value
        val started = previous.begin(range, access, manual)
        if (started == previous) return
        _steps.value = started
        if (access != SourceStatus.LOADING) return
        val startedAt = SystemClock.elapsedRealtime()
        try {
            val result = withContext(Dispatchers.IO) {
                val availability = read { gateway.availability() }
                val checked = when {
                    availability == null -> SourceStatus.FAILED
                    availability != Availability.AVAILABLE -> SourceStatus.UNAVAILABLE
                    else -> {
                        val granted = read { gateway.grantedPermissions() }
                        when {
                            granted == null -> SourceStatus.FAILED
                            gateway.dashboardPermission(DashboardSource.STEPS) !in granted -> SourceStatus.REVOKED
                            else -> SourceStatus.LOADING
                        }
                    }
                }
                if (checked != SourceStatus.LOADING) StepsReadResult(checked)
                else {
                    val dates = if (manual) listOf(range.today) else dashboardDates(range.today)
                    val counts = read { readStepCounts(range, now, dates, gateway::steps) }
                    if (counts != null) StepsReadResult(SourceStatus.READY, counts)
                    else {
                        // A permission may have been revoked while the aggregate was in flight.
                        val stillGranted = read { gateway.grantedPermissions() }
                        StepsReadResult(if (stillGranted != null &&
                            gateway.dashboardPermission(DashboardSource.STEPS) !in stillGranted) SourceStatus.REVOKED
                            else SourceStatus.FAILED)
                    }
                }
            }
            if (manual) delay(refreshProgressRemainingMillis(SystemClock.elapsedRealtime() - startedAt))
            val currentZone = ZoneId.systemDefault()
            val currentDay = DayBoundary.dayOf(Instant.now(), currentZone)
            val currentAccess = dashboardSourceStatus(DashboardSource.STEPS, settings.value?.dashboardSources, connection.value)
            _steps.value = _steps.value.finish(started.generation, range, result, manual,
                StepsRange(currentDay, currentZone), currentAccess)
        } catch (error: CancellationException) {
            _steps.value = _steps.value.cancel(started.generation, previous)
            throw error
        }
    }

    /** [turn] is set for a drink added in the sheet, never for an edit (DH-46, DH-48). */
    fun saveDrink(entry: DrinkEntry, bottle: Double?, turn: DrinkTurnTarget?, done: () -> Unit) = act(savingLocally = true) {
        container.drinks.save(entry, turn?.let(::turnWriter)) {
            _action.value = _action.value.afterLocalSave()
            done()
            // Preferences and diagnostics must not delay or redefine a committed drink.
            viewModelScope.launch {
                try {
                    if (bottle != null && validDrinkMl(bottle)) container.settings.setBottleSize(bottle)
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { }
                try {
                    container.telemetry.recordFeature("proposal_confirmed", "dashboard", detail = "drink", secondary = 1.0)
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { }
            }
        }?.let { container.sync.syncAfterDrink(it, ZoneId.systemDefault()) }
    }

    private fun turnWriter(target: DrinkTurnTarget): suspend (DrinkEntry) -> String = { saved ->
        container.chat.writeDrinkTurn(target.chat, target.daily, saved, target.chosenTime, ZonedDateTime.now())
    }

    /** DH-51: gone from the phone at once; Health Connect is told only when the Undo time is over. */
    fun deleteDrink(entry: DrinkEntry) = act {
        val removed = container.drinks.removeLocally(entry) ?: return@act
        container.messages.show(AppMessage("Deleted ${displayAmount(entry.volumeMl, "mL")} mL ${entry.label}", "Undo", DRINKS_WAIT,
            onAction = {
                container.launch {
                    if (!container.drinks.undoRemoval(removed)) container.messages.show("Couldn't undo. This drink changed.")
                }
            },
            onEnd = { container.launch { container.drinks.finishRemoval(removed) } }))
    }
    fun retryDrink(id: String) = act { container.drinks.retry(id) }
    fun loadExistingDrinks(show: (List<DrinkEntry>) -> Unit) = act(checkingExisting = true) {
        val startedAt = SystemClock.elapsedRealtime()
        val rows = container.database.drinkDao().all().filter { it.status in setOf(DRINK_LOCAL, DRINK_PENDING, DRINK_DELETING) &&
            it.id !in container.drinks.waitingForUndo.value }
        delay(refreshProgressRemainingMillis(SystemClock.elapsedRealtime() - startedAt))
        show(rows)
    }
    /** DH-41: which linked Food log entries still exist, for the card's chip. */
    suspend fun existingFoodIds(ids: Collection<String>): Set<String> =
        ids.filterTo(mutableSetOf()) { container.database.dayDao().entry(it) != null }

    fun syncExisting(entries: List<DrinkEntry>) = act { container.drinks.reviewedExisting(entries) }
    fun clearError() { if (!_action.value.busy) _action.value = DrinkAction() }

    private fun act(savingLocally: Boolean = false, checkingExisting: Boolean = false, block: suspend () -> Unit) {
        if (_action.value.busy) return
        _action.value = DrinkAction(busy = true, savingLocally = savingLocally, checkingExisting = checkingExisting)
        viewModelScope.launch {
            try {
                block()
                _action.value = DrinkAction()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _action.value = _action.value.failed(error)
            }
        }
    }

    private suspend fun <T> read(block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}
