package com.piyushdoorwar.ahaarly.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.NutritionRecord
import com.piyushdoorwar.ahaarly.core.model.FoodItem

/** HC-01..HC-07: the only place that talks to Health Connect. Writes only, never reads data. */
class HealthConnectGateway(private val context: Context) {

    enum class Availability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

    /** HC-01: write nutrition, nothing else. */
    val permissions: Set<String> = setOf(HealthPermission.getWritePermission(NutritionRecord::class))

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    /** HC-04 */
    fun availability(): Availability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> Availability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.NEEDS_UPDATE
        else -> Availability.UNAVAILABLE
    }

    suspend fun hasWritePermission(): Boolean =
        client.permissionController.getGrantedPermissions().containsAll(permissions)

    /** HC-03: hand this to `rememberLauncherForActivityResult`. */
    fun permissionContract() = PermissionController.createRequestPermissionResultContract()

    /**
     * HC-06, HC-07: one insert for all items. Client record ids make it an upsert, so
     * writing the same item twice leaves one record. Returns the Health Connect record ids.
     */
    suspend fun write(items: List<FoodItem>): List<String> =
        client.insertRecords(items.map(NutritionRecordMapper::toRecord)).recordIdsList
}
