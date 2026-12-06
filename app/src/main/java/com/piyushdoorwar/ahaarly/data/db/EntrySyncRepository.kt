package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.NutritionRules
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

class EntrySyncRepository(private val dao: DayDao, private val gateway: HealthConnectGateway) {
    suspend fun approve(
        day: LocalDate,
        reviewed: List<FoodEntry>,
        zone: ZoneId,
        canRead: () -> Boolean,
    ) {
        val entries = dao.entries(day.toString()).associateBy { it.id }
        val approved = reviewed.map { row ->
            check(entries[row.id] == row && row.status == "proposed")
            check(NutritionRules.violations(row.foodItem()).isEmpty())
            row.copy(status = "confirmed", updated_at = System.currentTimeMillis())
        }
        dao.updateEntries(approved)
        sync(day, approved, zone, canRead)
    }

    suspend fun retry(day: LocalDate, zone: ZoneId, canRead: () -> Boolean) {
        val pending = dao.entries(day.toString()).filter { it.status in setOf("confirmed", "sync_failed") }
        if (pending.isNotEmpty()) sync(day, pending, zone, canRead)
    }

    private suspend fun sync(
        day: LocalDate,
        entries: List<FoodEntry>,
        zone: ZoneId,
        canRead: () -> Boolean,
    ) {
        val items = entries.map(FoodEntry::foodItem)
        val now = System.currentTimeMillis()
        val updated = try {
            val grants = gateway.grantedPermissions()
            if (gateway.writePermission !in grants) {
                entries.map { it.failed("Health Connect permission not granted") }
            } else {
                val ids = gateway.write(items)
                val records = if (gateway.readPermission in grants && canRead()) {
                    gateway.readRange(
                        DayBoundary.startOf(day, zone).toInstant(),
                        DayBoundary.endExclusive(day, zone).toInstant(),
                    ).filter { it.metadata.dataOrigin.packageName == gateway.ownPackageName }
                        .associateBy { it.metadata.clientRecordId }
                } else null
                entries.mapIndexed { index, entry ->
                    val found = records?.get(entry.id)
                    if (records != null && (found == null || !NutritionRecordMapper.coreMatches(items[index], found))) {
                        entry.failed("The Health Connect record did not match the approved values")
                    } else {
                        entry.copy(
                            status = "synced",
                            hc_record_id = found?.metadata?.id ?: ids.getOrNull(index),
                            synced_at = now,
                            sync_error = null,
                            updated_at = now,
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            entries.map { it.failed("Health Connect permission not granted") }
        } catch (_: Exception) {
            entries.map { it.failed("Couldn't sync with Health Connect") }
        }
        dao.updateEntries(updated)
    }

    private fun FoodEntry.failed(message: String): FoodEntry =
        copy(status = "sync_failed", sync_error = message, updated_at = System.currentTimeMillis())
}
