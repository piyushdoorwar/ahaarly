package com.piyushdoorwar.ahaarly.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Volume
import androidx.health.connect.client.records.NutritionRecord
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import java.time.ZoneOffset
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.reflect.KClass
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.data.telemetry.AppTelemetry
import java.time.Instant
import kotlinx.coroutines.CancellationException

/** HC-01..HC-17 and HX-01..HX-02: the only place that talks to Health Connect. */
class HealthConnectGateway(
    private val context: Context,
    private val telemetry: AppTelemetry? = null,
) {

    enum class Availability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

    /** HC-01: write and read nutrition, nothing else. */
    val writePermission = HealthPermission.getWritePermission(NutritionRecord::class)
    val readPermission = HealthPermission.getReadPermission(NutritionRecord::class)
    val permissions = setOf(writePermission, readPermission)
    val historyPermission = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

    /** HX-01: one read permission per body and activity kind, requested only when I turn it on. */
    fun permission(kind: HealthKind): String = HealthPermission.getReadPermission(when (kind) {
        HealthKind.WEIGHT -> WeightRecord::class
        HealthKind.HEIGHT -> HeightRecord::class
        HealthKind.BODY_FAT -> BodyFatRecord::class
        HealthKind.STEPS -> StepsRecord::class
        HealthKind.ACTIVE_CALORIES -> ActiveCaloriesBurnedRecord::class
        HealthKind.EXERCISE -> ExerciseSessionRecord::class
    })

    val hydrationReadPermission = HealthPermission.getReadPermission(HydrationRecord::class)
    val hydrationWritePermission = HealthPermission.getWritePermission(HydrationRecord::class)

    fun dashboardPermission(source: DashboardSource): String = when (source) {
        DashboardSource.NUTRITION -> readPermission
        DashboardSource.HYDRATION -> hydrationReadPermission
        DashboardSource.STEPS -> permission(HealthKind.STEPS)
    }

    suspend fun readHydration(start: Instant, end: Instant): List<HydrationRecord> =
        if (start < end) observeHc(write = false, kind = "hydration") { records(HydrationRecord::class, start, end) }
        else emptyList()

    suspend fun steps(start: Instant, end: Instant): Long? =
        if (start < end) observeHc(write = false, kind = "steps") {
            client.aggregate(
                AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end)),
            )[StepsRecord.COUNT_TOTAL]
        } else null

    suspend fun writeDrink(drink: DrinkEntry) = observeHc(write = true, kind = "hydration") {
        val time = Instant.ofEpochMilli(drink.consumedAt)
        val offset = ZoneOffset.ofTotalSeconds(drink.offsetSeconds)
        client.insertRecords(listOf(HydrationRecord(
            startTime = time, startZoneOffset = offset,
            endTime = time.plusMillis(1), endZoneOffset = offset,
            volume = Volume.liters(drink.volumeMl / 1000),
            metadata = Metadata.manualEntry(clientRecordId = drink.id, clientRecordVersion = drink.syncVersion),
        )))
        Unit
    }

    suspend fun deleteDrink(id: String) = observeHc(write = true, kind = "hydration") {
        client.deleteRecords(HydrationRecord::class, emptyList(), listOf(id))
    }

    val ownPackageName: String get() = context.packageName

    fun sourceLabel(packageName: String): String = try {
        val manager = context.packageManager
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        packageName
    }

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    /** HC-04 */
    fun availability(): Availability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> Availability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.NEEDS_UPDATE
        else -> Availability.UNAVAILABLE
    }

    fun manageDataIntent() = HealthConnectClient.getHealthConnectManageDataIntent(context)

    fun supportsOlderHistory(): Boolean = availability() == Availability.AVAILABLE &&
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
        HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    fun historyLimit(enabled: Boolean, granted: Set<String>, today: LocalDate): LocalDate? =
        if (!enabled && historyPermission in granted) today.minusDays(30) else null

    suspend fun grantedPermissions(): Set<String> =
        if (availability() == Availability.AVAILABLE) client.permissionController.getGrantedPermissions()
        else emptySet()

    suspend fun hasWritePermission(): Boolean = writePermission in grantedPermissions()

    /** HC-03: hand this to `rememberLauncherForActivityResult`. */
    fun permissionContract() = PermissionController.createRequestPermissionResultContract()

    /**
     * HC-06, HC-07: one insert for all items. Client record ids make it an upsert, so
     * writing the same item twice leaves one record. Returns the Health Connect record ids.
     */
    suspend fun write(items: List<FoodItem>): List<String> = observeHc(write = true, kind = "nutrition") {
        client.insertRecords(items.map(NutritionRecordMapper::toRecord)).recordIdsList
    }

    suspend fun delete(clientId: String) = observeHc(write = true, kind = "nutrition") {
        client.deleteRecords(NutritionRecord::class, emptyList(), listOf(clientId))
    }

    /** HC-19: removes one Ahaarly record that has no local entry, by its Health Connect id. */
    suspend fun deleteRecord(recordId: String) = observeHc(write = true, kind = "nutrition") {
        client.deleteRecords(NutritionRecord::class, listOf(recordId), emptyList())
    }

    /**
     * HX-02: per-food-day summaries for one kind, as short text lines. Foreground only.
     * Weight, height, and body fat give the last reading of each day.
     */
    suspend fun summary(kind: HealthKind, days: ClosedRange<LocalDate>, zone: ZoneId): List<String> =
        observeHc(write = false, kind = kind.key) {
        val start = DayBoundary.startOf(days.start, zone).toInstant()
        val end = DayBoundary.endExclusive(days.endInclusive, zone).toInstant()
        fun day(instant: Instant) = DayBoundary.dayOf(instant, zone)
        when (kind) {
            HealthKind.WEIGHT -> records(WeightRecord::class, start, end).groupBy { day(it.time) }.toSortedMap()
                .map { (date, rows) -> "$date: ${round(rows.maxBy(WeightRecord::time).weight.inKilograms)} kg" }
            HealthKind.BODY_FAT -> records(BodyFatRecord::class, start, end).groupBy { day(it.time) }.toSortedMap()
                .map { (date, rows) -> "$date: ${round(rows.maxBy(BodyFatRecord::time).percentage.value)} %" }
            HealthKind.HEIGHT -> records(HeightRecord::class, start, end).groupBy { day(it.time) }.toSortedMap()
                .map { (date, rows) -> "$date: ${round(rows.maxBy(HeightRecord::time).height.inMeters * 100)} cm" }
            HealthKind.STEPS, HealthKind.ACTIVE_CALORIES -> generateSequence(days.start) { it.plusDays(1) }
                .takeWhile { it <= days.endInclusive }.toList().map { date ->
                    val from = DayBoundary.startOf(date, zone).toInstant()
                    val to = DayBoundary.endExclusive(date, zone).toInstant()
                    val result = if (kind == HealthKind.STEPS) {
                        client.aggregate(
                            AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(from, to)),
                        )[StepsRecord.COUNT_TOTAL]?.let { "$it steps" }
                    } else {
                        val range = TimeRangeFilter.between(from, to)
                        client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), range))[
                            ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.let { "${round(it.inKilocalories)} kcal active" }
                    }
                    "$date: ${result ?: "no data"}"
                }
            HealthKind.EXERCISE -> records(ExerciseSessionRecord::class, start, end).groupBy { day(it.startTime) }.toSortedMap()
                .map { (date, sessions) ->
                    "$date: " + sessions.joinToString("; ") { session ->
                        val type = session.title?.takeIf(String::isNotBlank) ?: exerciseName(session.exerciseType)
                        "$type ${Duration.between(session.startTime, session.endTime).toMinutes()} min"
                    }
                }
        }
    }

    private suspend fun <T : Record> records(type: KClass<T>, start: Instant, end: Instant): List<T> {
        val out = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(start, end), pageToken = pageToken))
            out += response.records
            pageToken = response.pageToken?.takeIf(String::isNotEmpty)
        } while (pageToken != null)
        return out
    }

    private fun exerciseName(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "walking"
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "running"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "cycling"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "swimming"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "hiking"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "yoga"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "strength training"
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
        ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON -> "badminton"
        ExerciseSessionRecord.EXERCISE_TYPE_TENNIS -> "tennis"
        ExerciseSessionRecord.EXERCISE_TYPE_CRICKET -> "cricket"
        ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "football"
        ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> "dancing"
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "elliptical"
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "rowing"
        ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING -> "stair climbing"
        else -> "exercise"
    }

    private fun round(value: Double): String = "%.1f".format(java.util.Locale.ROOT, value).removeSuffix(".0")

    /** HC-13: every nutrition record in [start, end), from any app. Foreground only (HC-17). */
    suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> =
        observeHc(write = false, kind = "nutrition") { records(NutritionRecord::class, start, end) }

    private suspend fun <T> observeHc(write: Boolean, kind: String, block: suspend () -> T): T = try {
        block().also { telemetry?.recordHealthConnect(write = write, kind = kind) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        telemetry?.recordError("hc_error", "dashboard", e)
        throw e
    }
}
