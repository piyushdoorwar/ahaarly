package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.NutritionRules
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

class EntrySyncRepository(private val dao: DayDao, private val gateway: HealthConnectGateway, private val settings: SettingsStore) {
    suspend fun approve(
        reviewed: List<FoodEntry>,
        zone: ZoneId,
        canRead: (LocalDate) -> Boolean,
    ) {
        val approved = reviewed.map { row ->
            check(dao.entry(row.id) == row && row.status == "proposed")
            check(NutritionRules.violations(row.foodItem()).isEmpty())
            row.copy(status = "confirmed", updated_at = System.currentTimeMillis())
        }
        dao.updateEntries(approved)
        sync(approved, zone, canRead)
    }

    suspend fun approveNew(row: FoodEntry, zone: ZoneId, canRead: (LocalDate) -> Boolean) {
        check(NutritionRules.violations(row.foodItem()).isEmpty())
        val confirmed = row.copy(status = "confirmed")
        dao.insertEntries(listOf(confirmed))
        sync(listOf(confirmed), zone, canRead)
    }

    suspend fun approveEdit(original: FoodEntry, edited: FoodEntry, zone: ZoneId, canRead: (LocalDate) -> Boolean) {
        check(original.id == edited.id && dao.entry(original.id) == original && original.isLogged())
        check(NutritionRules.violations(edited.foodItem()).isEmpty())
        val confirmed = edited.copy(status = "confirmed", hc_version = original.hc_version + 1)
        dao.updateEntries(listOf(confirmed))
        sync(listOf(confirmed), zone, canRead)
    }

    suspend fun delete(reviewed: FoodEntry): String? {
        val current = dao.entry(reviewed.id) ?: return null
        check(current == reviewed && (current.isLogged() || current.status == "pending_delete"))
        val pending = current.copy(status = "pending_delete", sync_error = null)
        dao.updateEntries(listOf(pending))
        return try {
            if (gateway.availability() != HealthConnectGateway.Availability.AVAILABLE) {
                val reason = "Health Connect is unavailable"
                dao.updateEntries(listOf(pending.copy(sync_error = reason)))
                return reason
            }
            if (!gateway.hasWritePermission()) throw SecurityException()
            gateway.delete(pending.id)
            dao.finishDelete(pending.id)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = if (e is SecurityException) "Health Connect permission not granted" else "Couldn't remove from Health Connect"
            dao.updateEntries(listOf(pending.copy(sync_error = reason)))
            reason
        }
    }

    suspend fun retry(day: LocalDate, zone: ZoneId, canRead: (LocalDate) -> Boolean) {
        val rows = dao.entries(day.toString())
        val pending = rows.filter { it.status in setOf("confirmed", "sync_failed") }
        if (pending.isNotEmpty()) sync(pending, zone, canRead)
        rows.filter { it.status == "pending_delete" }.forEach { delete(it) }
    }

    private suspend fun sync(
        entries: List<FoodEntry>,
        zone: ZoneId,
        canRead: (LocalDate) -> Boolean,
    ) {
        val items = entries.map(FoodEntry::foodItem)
        val now = System.currentTimeMillis()
        if (gateway.availability() != HealthConnectGateway.Availability.AVAILABLE) {
            dao.updateEntries(entries.map { it.failed("Health Connect is unavailable") })
            return
        }
        val updated = try {
            val grants = gateway.grantedPermissions()
            if (gateway.writePermission !in grants) {
                entries.map { it.failed("Health Connect permission not granted") }
            } else {
                val ids = gateway.write(items)
                val today = DayBoundary.dayOf(Instant.ofEpochMilli(now), zone)
                val limit = gateway.historyLimit(settings.values.first().olderHistory, grants, today)
                val days = if (gateway.readPermission in grants) entries.map { LocalDate.parse(it.date) }
                    .distinct().filter { (limit == null || it >= limit) && canRead(it) } else emptyList()
                val records = days.flatMap { day ->
                    if (!canRead(day)) return@flatMap emptyList()
                    gateway.readRange(
                        DayBoundary.startOf(day, zone).toInstant(),
                        DayBoundary.endExclusive(day, zone).toInstant(),
                    )
                }.filter { it.metadata.dataOrigin.packageName == gateway.ownPackageName }
                    .associateBy { it.metadata.clientRecordId }
                entries.mapIndexed { index, entry ->
                    val found = records[entry.id]
                    if (LocalDate.parse(entry.date) in days && canRead(LocalDate.parse(entry.date)) &&
                        (found == null || !NutritionRecordMapper.coreMatches(items[index], found))) {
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
