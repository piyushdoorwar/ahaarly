package com.piyushdoorwar.ahaarly.data.goal

import com.piyushdoorwar.ahaarly.core.goal.ActivityDay
import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.GoalInputs
import com.piyushdoorwar.ahaarly.core.goal.GoalOutcome
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
import com.piyushdoorwar.ahaarly.core.goal.ProteinOutcome
import com.piyushdoorwar.ahaarly.core.goal.Reading
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** CG-02, CG-06, CG-17: what Health Connect gave for one food day's goal; read in the foreground only. */
data class GoalReadings(
    val day: LocalDate,
    val weights: List<Reading> = emptyList(),
    val heights: List<Reading> = emptyList(),
    val activity: List<ActivityDay> = emptyList(),
    /** The four read permissions the goal uses that are granted; empty when Health Connect is unavailable. */
    val granted: Set<HealthKind> = emptySet(),
    val available: Boolean = true,
    /** CG-09a: a read failed with an error (not "no data"). */
    val failed: Boolean = false,
    /** PT-11: the steps or active calories read failed, so the protein target treats me as not active. */
    val activityFailed: Boolean = false,
)

/** PT-02: today's protein target from About me and the same readings as the calorie goal. */
fun proteinOutcome(about: AboutMe, readings: GoalReadings?, day: LocalDate): ProteinOutcome {
    val inputs = goalInputs(about, readings)
    return ProteinGoal.compute(if (readings?.activityFailed == true) inputs.copy(activity = emptyList()) else inputs,
        about.strength, day)
}

/** CG-23..CG-27: what Personal information reads each time it opens; kept only while it is on screen. */
data class BodyReadings(
    val weights: List<Reading> = emptyList(),
    val heights: List<Reading> = emptyList(),
    val available: Boolean = true,
    /** A granted read failed with an error. */
    val failed: Boolean = false,
)

/** CG-01, CG-02: the calculator's inputs from About me (saved or a draft) and today's readings. */
fun goalInputs(about: AboutMe, readings: GoalReadings?): GoalInputs = GoalInputs(
    birthYear = about.birthYear, sex = about.sex, goal = about.goal,
    weight = CalorieGoal.chooseWeight(readings?.weights.orEmpty(), about.weightKg?.let { Reading(it, about.weightSavedAt ?: 0L) }),
    height = CalorieGoal.chooseHeight(readings?.heights.orEmpty(), about.heightCm?.let { Reading(it, about.heightSavedAt ?: 0L) }),
    activity = readings?.activity.orEmpty(),
)

/**
 * CG-09..CG-09b: works out today's automatic calorie goal once per food day, the first time the app is in the
 * foreground, and again the same day only after a saved edit or a recovered read. Fixed mode makes no reads (CG-17).
 * Everything stays on the phone; nothing here reaches Ahaarly's server (CG-20).
 */
class CalorieGoalService(
    private val settings: SettingsStore,
    private val health: HealthConnectGateway,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()
    private val _readings = MutableStateFlow<GoalReadings?>(null)
    /** The last readings, for the Daily targets preview of unsaved edits (CG-13). */
    val readings: StateFlow<GoalReadings?> = _readings.asStateFlow()
    private val _attempted = MutableStateFlow<LocalDate?>(null)
    /** CG-09a: the food day whose first attempt has finished; until then the target is a placeholder. */
    val attempted: StateFlow<LocalDate?> = _attempted.asStateFlow()
    private var failedAt = 0L
    /** CG-09c: when today's goal from the earlier shares was last tried again. */
    private var reworkedAt: Long? = null

    private fun today(): LocalDate = DayBoundary.dayOf(Instant.ofEpochMilli(clock()), ZoneId.systemDefault())

    /** CG-09: call while the app is in the foreground; it does nothing once today's goal is worked out. */
    suspend fun ensureToday() = lock.withLock {
        adoptAutomatic()
        val current = settings.values.first()
        if (!current.aboutMe.automaticTargets) return@withLock
        val day = today()
        // CG-09c: today's stored goal used the earlier shares, so work it out once more with a fresh read.
        if (current.automaticGoalFor(day)?.let { it.shares < CalorieGoal.SHARES } == true) {
            val last = reworkedAt
            if (last == null || clock() - last >= RETRY_MS) {
                reworkedAt = clock()
                compute(read(day), day, keepRecorded = true, rework = true)
            }
            return@withLock
        }
        val cached = _readings.value?.takeIf { it.day == day }
        if (_attempted.value == day) {
            // CG-09a: retry a failed read now and then, and work the goal out again once it succeeds.
            if (cached?.failed != true || clock() - failedAt < RETRY_MS) return@withLock
        } else if (cached == null && (!current.aboutMe.automaticCalories || current.automaticGoalFor(day) != null) &&
            (!current.aboutMe.automaticProtein || current.automaticProteinFor(day) != null)) {
            // Already worked out earlier this food day (for example before a restart): it holds for the day.
            _attempted.value = day
            return@withLock
        }
        val read = read(day)
        if (read.failed && cached != null && cached.failed && _attempted.value == day) {
            failedAt = clock()
            return@withLock
        }
        // After a restart, a number already recorded today holds; only the missing one is worked out.
        compute(read, day, keepRecorded = cached == null && _attempted.value != day)
    }

    /**
     * CG-09: a saved change to an input or the mode, or a permission just granted for the goal (CG-17), works
     * today's goal out again at once, with a fresh foreground read.
     */
    suspend fun recomputeAfterEdit() = lock.withLock {
        adoptAutomatic()
        val current = settings.values.first()
        if (!current.aboutMe.automaticTargets) return@withLock
        val day = today()
        compute(read(day), day)
    }

    /** CG-12: an unchosen user on Fixed moves to Automatic once both targets can be worked out. */
    private suspend fun adoptAutomatic() {
        val about = settings.values.first().aboutMe
        if (CalorieGoal.modeChosen(about.calorieMode, about.proteinMode) || about.automaticTargets) return
        val day = today()
        val read = _readings.value?.takeIf { it.day == day } ?: read(day)
        if (read.failed) return
        if (CalorieGoal.compute(goalInputs(about, read), day) is GoalOutcome.Ready &&
            proteinOutcome(about, read, day) is ProteinOutcome.Ready) settings.adoptAutomaticMode()
    }

    /** CG-13: readings for the Daily targets preview; reads only when none were read this food day. */
    suspend fun previewReadings(): GoalReadings? = lock.withLock {
        val day = today()
        _readings.value?.takeIf { it.day == day } ?: read(day)
    }

    /**
     * CG-27: the newest weight and height for display, read whenever the permission is granted, Fixed or not.
     * Nothing is cached, stored or recorded.
     */
    suspend fun bodyReadings(): BodyReadings = withContext(Dispatchers.IO) {
        val available = try {
            health.availability() == HealthConnectGateway.Availability.AVAILABLE
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!available) return@withContext BodyReadings(available = false)
        val granted = try {
            health.grantedPermissions()
        } catch (e: CancellationException) { throw e } catch (_: Exception) { return@withContext BodyReadings(failed = true) }
        val now = Instant.ofEpochMilli(clock())
        var failed = false
        suspend fun read(kind: HealthKind): List<Reading> {
            if (health.permission(kind) !in granted) return emptyList()
            return try { health.recentReadings(kind, now) } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true; emptyList() }
        }
        val weights = read(HealthKind.WEIGHT)
        val heights = read(HealthKind.HEIGHT)
        BodyReadings(weights, heights, failed = failed)
    }

    /** [rework] replaces a stored calorie goal of the earlier shares, only when the read and the goal succeed (CG-09c). */
    private suspend fun compute(read: GoalReadings, day: LocalDate, keepRecorded: Boolean = false, rework: Boolean = false) {
        if (read.failed) failedAt = clock()
        val current = settings.values.first()
        val about = current.aboutMe
        if (about.automaticCalories && (rework || !(keepRecorded && current.automaticGoalFor(day) != null))) {
            val goal = (CalorieGoal.compute(goalInputs(about, read), day) as? GoalOutcome.Ready)?.goal
            if (!rework || (goal != null && !read.failed)) settings.recordAutomaticGoal(day, goal)
        }
        if (about.automaticProtein && !(keepRecorded && current.automaticProteinFor(day) != null)) {
            settings.recordAutomaticProtein(day, (proteinOutcome(about, read, day) as? ProteinOutcome.Ready)?.target)
        }
        _attempted.value = day
    }

    private suspend fun read(day: LocalDate): GoalReadings = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val now = Instant.ofEpochMilli(clock())
        val available = try {
            health.availability() == HealthConnectGateway.Availability.AVAILABLE
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        // HC-04: without Health Connect the goal uses the Profile values and no activity credit.
        if (!available) return@withContext GoalReadings(day, available = false).also { _readings.value = it }
        val granted = try {
            health.grantedPermissions().let { permissions -> HealthKind.entries.filter { health.permission(it) in permissions }.toSet() }
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            return@withContext GoalReadings(day, failed = true).also { _readings.value = it }
        }
        var failed = false
        var activityFailed = false
        suspend fun <T> attempt(kind: HealthKind, block: suspend () -> T): T? {
            if (kind !in granted) return null
            return try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) {
                failed = true
                if (kind == HealthKind.STEPS || kind == HealthKind.ACTIVE_CALORIES) activityFailed = true
                null
            }
        }
        val dates = CalorieGoal.activityDates(day)
        val range = dates.first()..dates.last()
        val weights = attempt(HealthKind.WEIGHT) { health.recentReadings(HealthKind.WEIGHT, now) }.orEmpty()
        val heights = attempt(HealthKind.HEIGHT) { health.recentReadings(HealthKind.HEIGHT, now) }.orEmpty()
        val active = attempt(HealthKind.ACTIVE_CALORIES) { health.dailyActivity(HealthKind.ACTIVE_CALORIES, range) }.orEmpty()
        val steps = attempt(HealthKind.STEPS) { health.dailyActivity(HealthKind.STEPS, range) }.orEmpty()
        GoalReadings(
            day, weights, heights,
            dates.map { ActivityDay(it, active[it], steps[it]?.toLong()) },
            granted, available = true, failed = failed, activityFailed = activityFailed,
        ).also { _readings.value = it }
    }

    companion object {
        /** CG-09a: how often a failed read is tried again while the app is in the foreground. */
        const val RETRY_MS = 5 * 60_000L
        /** CG-17: the four read permissions the goal uses. */
        val KINDS: List<HealthKind> = listOf(HealthKind.WEIGHT, HealthKind.HEIGHT, HealthKind.STEPS, HealthKind.ACTIVE_CALORIES)
    }
}
