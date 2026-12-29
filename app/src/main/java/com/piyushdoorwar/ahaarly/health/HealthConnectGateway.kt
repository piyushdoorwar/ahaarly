package com.piyushdoorwar.ahaarly.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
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
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.goal.Reading
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.data.telemetry.AppTelemetry
import java.time.Instant
import kotlinx.coroutines.CancellationException

/** RL-28: write-side boundary, including optional nutrition and hydration receipt verification. */
interface HealthSyncGateway {
    val writePermission: String
    val readPermission: String
    val hydrationWritePermission: String
    val hydrationReadPermission: String get() = HealthPermission.getReadPermission(HydrationRecord::class)
    val ownPackageName: String
    fun availability(): HealthConnectGateway.Availability
    suspend fun grantedPermissions(): Set<String>
    suspend fun hasWritePermission(): Boolean
    suspend fun write(items: List<FoodItem>): List<String>
    suspend fun delete(clientId: String)
    suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord>
    suspend fun readHydration(start: Instant, end: Instant): List<HydrationRecord> =
        throw UnsupportedOperationException("Hydration receipt reading is unavailable")
    suspend fun writeDrink(drink: DrinkEntry)
    suspend fun deleteDrink(id: String)
}

/** HC-01..HC-17 and HX-01..HX-02: the only place that talks to Health Connect. */
class HealthConnectGateway(
    private val context: Context,
    private val telemetry: AppTelemetry? = null,
) : HealthSyncGateway {

    enum class Availability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

    /** HC-01: write and read nutrition, nothing else. */
    override val writePermission = HealthPermission.getWritePermission(NutritionRecord::class)
    override val readPermission = HealthPermission.getReadPermission(NutritionRecord::class)
    val permissions = setOf(writePermission, readPermission)

    /** HX-01: one read permission per body and activity kind, requested only when I turn it on. */
    fun permission(kind: HealthKind): String = HealthPermission.getReadPermission(when (kind) {
        HealthKind.WEIGHT -> WeightRecord::class
        HealthKind.HEIGHT -> HeightRecord::class
        HealthKind.STEPS -> StepsRecord::class
        HealthKind.ACTIVE_CALORIES -> ActiveCaloriesBurnedRecord::class
    })

    /**
     * ON-06: the one request on the onboarding Permissions step covers every type the app reads or writes, so
     * nothing asks again later: nutrition, hydration, steps, weight, height and active calories.
     */
    fun onboardingPermissions(): Set<String> = buildSet {
        addAll(permissions)
        add(hydrationReadPermission)
        add(hydrationWritePermission)
        HealthKind.entries.forEach { add(permission(it)) }
    }

    override val hydrationReadPermission = HealthPermission.getReadPermission(HydrationRecord::class)
    override val hydrationWritePermission = HealthPermission.getWritePermission(HydrationRecord::class)

    fun dashboardPermission(source: DashboardSource): String = when (source) {
        DashboardSource.NUTRITION -> readPermission
        DashboardSource.HYDRATION -> hydrationReadPermission
        DashboardSource.STEPS -> permission(HealthKind.STEPS)
    }

    override suspend fun readHydration(start: Instant, end: Instant): List<HydrationRecord> =
        if (start < end) observeHc(write = false, kind = "hydration") { records(HydrationRecord::class, start, end) }
        else emptyList()

    suspend fun steps(start: Instant, end: Instant): Long? =
        if (start < end) observeHc(write = false, kind = "steps") {
            client.aggregate(
                AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end)),
            )[StepsRecord.COUNT_TOTAL]
        } else null

    override suspend fun writeDrink(drink: DrinkEntry) = observeHc(write = true, kind = "hydration", screen = "day_chat") {
        client.insertRecords(listOf(hydrationRecord(drink)))
        Unit
    }

    override suspend fun deleteDrink(id: String) = observeHc(write = true, kind = "hydration") {
        client.deleteRecords(HydrationRecord::class, emptyList(), listOf(id))
    }

    override val ownPackageName: String get() = context.packageName

    fun sourceLabel(packageName: String): String = try {
        val manager = context.packageManager
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        packageName
    }

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    /** HC-04 */
    override fun availability(): Availability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> Availability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.NEEDS_UPDATE
        else -> Availability.UNAVAILABLE
    }

    fun manageDataIntent() = HealthConnectClient.getHealthConnectManageDataIntent(context)

    override suspend fun grantedPermissions(): Set<String> =
        if (availability() == Availability.AVAILABLE) client.permissionController.getGrantedPermissions()
        else emptySet()

    override suspend fun hasWritePermission(): Boolean = writePermission in grantedPermissions()

    /** HC-03: hand this to `rememberLauncherForActivityResult`. */
    fun permissionContract() = PermissionController.createRequestPermissionResultContract()

    /**
     * HC-06, HC-07: one insert for all items. Client record ids make it an upsert, so
     * writing the same item twice leaves one record. Returns the Health Connect record ids.
     */
    override suspend fun write(items: List<FoodItem>): List<String> = observeHc(write = true, kind = "nutrition") {
        client.insertRecords(items.map(NutritionRecordMapper::toRecord)).recordIdsList
    }

    override suspend fun delete(clientId: String) = observeHc(write = true, kind = "nutrition") {
        client.deleteRecords(NutritionRecord::class, emptyList(), listOf(clientId))
    }

    /** HC-19: removes one Ahaarly record that has no local entry, by its Health Connect id. */
    suspend fun deleteRecord(recordId: String) = observeHc(write = true, kind = "nutrition") {
        client.deleteRecords(NutritionRecord::class, listOf(recordId), emptyList())
    }

    /**
     * HX-02: per-food-day summaries for one kind, as short text lines. Foreground only.
     * Weight and height give the last reading of each day.
     */
    suspend fun summary(kind: HealthKind, days: ClosedRange<LocalDate>, zone: ZoneId, screen: String = "day_chat"): List<String> =
        observeHc(write = false, kind = kind.key, screen = screen) {
        val start = DayBoundary.startOf(days.start, zone).toInstant()
        val end = DayBoundary.endExclusive(days.endInclusive, zone).toInstant()
        fun day(instant: Instant) = DayBoundary.dayOf(instant, zone)
        when (kind) {
            HealthKind.WEIGHT -> records(WeightRecord::class, start, end).groupBy { day(it.time) }.toSortedMap()
                .map { (date, rows) -> "$date: ${round(rows.maxBy(WeightRecord::time).weight.inKilograms)} kg" }
            HealthKind.HEIGHT -> records(HeightRecord::class, start, end).groupBy { day(it.time) }.toSortedMap()
                .map { (date, rows) -> "$date: ${round(rows.maxBy(HeightRecord::time).height.inMeters * 100)} cm" }
            HealthKind.STEPS, HealthKind.ACTIVE_CALORIES -> {
                val startLocal = DayBoundary.startOf(days.start, zone).toLocalDateTime()
                val endLocal = DayBoundary.endExclusive(days.endInclusive, zone).toLocalDateTime()
                val metric = if (kind == HealthKind.STEPS) StepsRecord.COUNT_TOTAL else ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
                val buckets = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(metric),
                        timeRangeFilter = TimeRangeFilter.between(startLocal, endLocal),
                        timeRangeSlicer = Period.ofDays(1),
                    ),
                ).associateBy { it.startTime.toLocalDate() }
                generateSequence(days.start) { it.plusDays(1) }
                    .takeWhile { it <= days.endInclusive }.toList().map { date ->
                        val bucket = buckets[date]?.result
                        val result = if (kind == HealthKind.STEPS) {
                            bucket?.get(StepsRecord.COUNT_TOTAL)?.let { "$it steps" }
                        } else {
                            bucket?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.let { "${round(it.inKilocalories)} kcal active" }
                        }
                        "$date: ${result ?: "no data"}"
                    }
            }
        }
    }

    /**
     * CG-02, CG-17: the newest weight (kg) or height (cm) readings before [until], newest first, from any app.
     * Foreground only (HC-17). An out-of-range newest reading is skipped by the caller for the next one.
     */
    suspend fun recentReadings(kind: HealthKind, until: Instant, limit: Int = 20): List<Reading> =
        observeHc(write = false, kind = kind.key) {
            when (kind) {
                HealthKind.WEIGHT -> client.readRecords(ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.before(until),
                    ascendingOrder = false, pageSize = limit)).records.map { Reading(it.weight.inKilograms, it.time.toEpochMilli(), it.zoneOffset?.totalSeconds) }
                HealthKind.HEIGHT -> client.readRecords(ReadRecordsRequest(HeightRecord::class, TimeRangeFilter.before(until),
                    ascendingOrder = false, pageSize = limit)).records.map { Reading(it.height.inMeters * 100, it.time.toEpochMilli(), it.zoneOffset?.totalSeconds) }
                HealthKind.STEPS, HealthKind.ACTIVE_CALORIES -> throw IllegalArgumentException("Not a body measurement")
            }
        }

    /**
     * CG-06: Health Connect's per-food-day aggregate (DC-03 04:00 bounds, its overlap handling across apps)
     * of active kilocalories or steps for [days]. A day with no bucket or no value is left out. Foreground only.
     */
    suspend fun dailyActivity(kind: HealthKind, days: ClosedRange<LocalDate>, zone: ZoneId): Map<LocalDate, Double> =
        observeHc(write = false, kind = kind.key) {
            val metric = when (kind) {
                HealthKind.STEPS -> StepsRecord.COUNT_TOTAL
                HealthKind.ACTIVE_CALORIES -> ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
                HealthKind.WEIGHT, HealthKind.HEIGHT -> throw IllegalArgumentException("Not an activity aggregate")
            }
            client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(metric),
                    timeRangeFilter = TimeRangeFilter.between(
                        DayBoundary.startOf(days.start, zone).toLocalDateTime(),
                        DayBoundary.endExclusive(days.endInclusive, zone).toLocalDateTime(),
                    ),
                    timeRangeSlicer = Period.ofDays(1),
                ),
            ).mapNotNull { bucket ->
                val value = if (kind == HealthKind.STEPS) bucket.result[StepsRecord.COUNT_TOTAL]?.toDouble()
                else bucket.result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                value?.let { bucket.startTime.toLocalDate() to it }
            }.toMap()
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

    private fun round(value: Double): String = "%.1f".format(java.util.Locale.ROOT, value).removeSuffix(".0")

    /** HC-13: every nutrition record in [start, end), from any app. Foreground only (HC-17). */
    override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> =
        observeHc(write = false, kind = "nutrition") { records(NutritionRecord::class, start, end) }

    private suspend fun <T> observeHc(write: Boolean, kind: String, screen: String = if (write) "day_chat" else "dashboard", block: suspend () -> T): T = try {
        block().also { telemetry?.recordHealthConnect(write = write, kind = kind) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        telemetry?.recordError("hc_error", screen, e)
        throw if (e.saysBusy()) com.piyushdoorwar.ahaarly.core.health.HealthConnectBusy(e) else e
    }
}

/** HC-22: the platform's two "not now" answers, in the exception itself or in what it wraps. */
internal fun Throwable.saysBusy(): Boolean = generateSequence(this) { it.cause.takeIf { cause -> cause !== it } }.take(5)
    .filterIsInstance<android.health.connect.HealthConnectException>().any {
        it.errorCode == android.health.connect.HealthConnectException.ERROR_DATA_SYNC_IN_PROGRESS ||
            it.errorCode == android.health.connect.HealthConnectException.ERROR_RATE_LIMIT_EXCEEDED &&
            // The same code also means one request was too large, which waiting does not help.
            it.message?.contains("size exceeded") != true
    }

// RSI-05 / DH-16: the retry comparator uses exactly the record sent by the write path.
internal fun hydrationRecord(drink: DrinkEntry): HydrationRecord {
    val time = Instant.ofEpochMilli(drink.consumedAt)
    val offset = ZoneOffset.ofTotalSeconds(drink.offsetSeconds)
    return HydrationRecord(
        startTime = time, startZoneOffset = offset,
        endTime = time.plusMillis(1), endZoneOffset = offset,
        volume = Volume.liters(drink.volumeMl / 1000),
        metadata = Metadata.manualEntry(clientRecordId = drink.id, clientRecordVersion = drink.syncVersion),
    )
}

internal enum class DrinkReceiptDecision { REPLAY, MATCHED, CONFLICT }

internal fun classifyDrinkReceipt(
    drink: DrinkEntry, records: List<HydrationRecord>, ownPackageName: String,
): DrinkReceiptDecision {
    val relevant = records.filter {
        it.metadata.dataOrigin.packageName == ownPackageName &&
            it.metadata.clientRecordId == drink.id &&
            it.metadata.clientRecordVersion >= drink.syncVersion
    }
    if (relevant.isEmpty()) return DrinkReceiptDecision.REPLAY
    val expected = hydrationRecord(drink)
    // Identical read rows do not constitute distinct persisted records.
    // Conflicting payloads for a single identity still fail closed.
    val found = relevant.distinct().singleOrNull() ?: return DrinkReceiptDecision.CONFLICT
    return if (found.metadata.clientRecordVersion == drink.syncVersion &&
        found.startTime == expected.startTime && found.endTime == expected.endTime &&
        found.startZoneOffset == expected.startZoneOffset && found.endZoneOffset == expected.endZoneOffset &&
        kotlin.math.abs(found.volume.inLiters - expected.volume.inLiters) <= 0.000000001
    ) DrinkReceiptDecision.MATCHED else DrinkReceiptDecision.CONFLICT
}
