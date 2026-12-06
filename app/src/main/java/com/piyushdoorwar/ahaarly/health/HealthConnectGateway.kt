package com.piyushdoorwar.ahaarly.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import java.time.Instant

/** HC-01..HC-17: the only place that talks to Health Connect. Nutrition only. */
class HealthConnectGateway(private val context: Context) {

    enum class Availability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

    /** HC-01: write and read nutrition, nothing else. */
    val writePermission = HealthPermission.getWritePermission(NutritionRecord::class)
    val readPermission = HealthPermission.getReadPermission(NutritionRecord::class)
    val permissions = setOf(writePermission, readPermission)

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
    suspend fun write(items: List<FoodItem>): List<String> =
        client.insertRecords(items.map(NutritionRecordMapper::toRecord)).recordIdsList

    suspend fun delete(clientId: String) = client.deleteRecords(NutritionRecord::class, emptyList(), listOf(clientId))

    /** HC-13: every nutrition record in [start, end), from any app. Foreground only (HC-17). */
    suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> {
        val out = mutableListOf<NutritionRecord>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = NutritionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    pageToken = pageToken,
                ),
            )
            out += response.records
            pageToken = response.pageToken
        } while (pageToken != null)
        return out
    }
}
