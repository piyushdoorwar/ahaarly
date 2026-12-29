package com.piyushdoorwar.ahaarly.ui.day

import androidx.health.connect.client.records.NutritionRecord
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.NutritionRules
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.DayDao
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.Json

/** HC-15, HC-21: how a synced entry differs from Health Connect. [held] are the values it has there, or null when it is missing. */
internal data class LogDifference(val held: Map<String, Double>?, val version: Long = 0) {
    val missing get() = held == null
    val mark get() = if (missing) "Not in Health Connect" else "Changed in Health Connect"

    /** HC-21: [entry] with the energy and nutrients Health Connect holds. Name, amount, meal and time stay as logged. */
    fun heldEntry(entry: FoodEntry): FoodEntry? {
        val values = held ?: return null
        if (NutrientCatalog.required.any { it.key !in values }) return null
        return entry.copy(
            kcal = values.getValue("kcal"), protein_g = values.getValue("protein_g"), carbs_g = values.getValue("carbs_g"),
            fat_g = values.getValue("fat_g"), fiber_g = values["fiber_g"],
            nutrients = Json.encodeToString(values.filterKeys { NutrientCatalog[it]?.core == false }),
            hc_version = maxOf(entry.hc_version, version),
        ).takeIf { NutritionRules.violations(it.foodItem()).isEmpty() }
    }
}

internal data class DayHealthSnapshot(
    val orphans: List<OrphanRecord>,
    val logIssues: Map<String, LogDifference>,
    val otherNutrition: List<OtherNutrition>,
)

/** APP-7: Health Connect day verification, third-party nutrition reads, and orphan record recovery for DayViewModel. */
internal class DayHealthConnectHelper(
    private val dao: DayDao,
    private val health: HealthConnectGateway,
) {
    suspend fun loadDaySnapshot(date: LocalDate, today: LocalDate, zone: ZoneId): DayHealthSnapshot? {
        val granted = health.grantedPermissions()
        if (health.readPermission !in granted) return null
        val limit = Lookups.legacyHistoryLimit(granted, today)
        if (limit != null && date < limit) return null
        val start = DayBoundary.startOf(date, zone).toInstant()
        val end = DayBoundary.endExclusive(date, zone).toInstant()
        val records = health.readRange(start, end)
        val own = records.filter { it.metadata.dataOrigin.packageName == health.ownPackageName }
            .associateBy { it.metadata.clientRecordId }
        val dayEntries = dao.entries(date.toString())
        val local = dayEntries.filter { it.status == "synced" }
        val known = dayEntries.map(FoodEntry::id).toSet()
        // HC-19: Ahaarly's own records with no local entry, such as after restoring an older backup.
        val orphanRecords = records.filter {
            it.metadata.dataOrigin.packageName == health.ownPackageName && it.metadata.clientRecordId !in known &&
                it.startTime >= start && it.startTime < end &&
                (it.metadata.clientRecordId?.let { id -> dao.entry(id) == null } != false)
        }.sortedBy { it.startTime }.map { record -> orphan(record, date, zone) }
        val logIssues = local.mapNotNull { entry ->
            val stored = own[entry.id]
            when {
                stored == null -> entry.id to LogDifference(null)
                !NutritionRecordMapper.coreMatches(entry.foodItem(), stored) -> entry.id to
                    LogDifference(NutritionRecordMapper.readNutrients(stored), stored.metadata.clientRecordVersion)
                else -> null
            }
        }.toMap()
        val otherNutrition = records.asSequence()
            .filter { it.metadata.dataOrigin.packageName != health.ownPackageName }
            .filter { it.startTime >= start && it.startTime < end }
            .sortedBy { it.startTime }
            .map {
                OtherNutrition(
                    id = it.metadata.id,
                    name = it.name.orEmpty().ifBlank { "Nutrition record" },
                    source = health.sourceLabel(it.metadata.dataOrigin.packageName),
                    time = it.startTime.atZone(zone),
                    kcal = it.energy?.inKilocalories,
                )
            }.toList()
        return DayHealthSnapshot(orphanRecords, logIssues, otherNutrition)
    }

    /** HC-19 / FL-18: revalidate ownership and identity on the visible day before acting. */
    suspend fun readOrphanForRecovery(attempt: OrphanRecoveryAttempt, canRead: (LocalDate) -> Boolean): OrphanRecord {
        if (!canRead(attempt.day)) throw OrphanRecoveryUnavailable()
        val granted = health.grantedPermissions()
        if (health.readPermission !in granted ||
            (attempt.kind == OrphanRecoveryKind.REMOVE && health.writePermission !in granted)
        ) throw SecurityException()
        val zone = ZoneId.systemDefault()
        val start = DayBoundary.startOf(attempt.day, zone).toInstant()
        val end = DayBoundary.endExclusive(attempt.day, zone).toInstant()
        val record = health.readRange(start, end).firstOrNull {
            it.metadata.id == attempt.record.recordId && it.startTime >= start && it.startTime < end
        } ?: throw StaleOrphanRecovery()
        if (!canRead(attempt.day)) throw OrphanRecoveryUnavailable()
        val clientId = record.metadata.clientRecordId
        val localExists = clientId?.let { dao.entry(it) != null } == true
        if (!matchesOrphanTarget(
                attempt.record, record.metadata.id, clientId,
                record.metadata.dataOrigin.packageName == health.ownPackageName, localExists,
            )
        ) throw StaleOrphanRecovery()
        if (!canRead(attempt.day)) throw OrphanRecoveryUnavailable()
        return orphan(record, attempt.day, zone)
    }

    private fun orphan(record: NutritionRecord, date: LocalDate, zone: ZoneId): OrphanRecord {
        val values = NutritionRecordMapper.readNutrients(record)
        val name = record.name.orEmpty().ifBlank { "Nutrition record" }
        val offset = record.startZoneOffset ?: zone.rules.getOffset(record.startTime)
        val now = System.currentTimeMillis()
        val entry = record.metadata.clientRecordId?.let { clientId ->
            FoodEntry(
                id = clientId, date = date.toString(), eaten_at = record.startTime.toEpochMilli(),
                eaten_at_offset = offset.totalSeconds, meal_type = NutritionRecordMapper.mealOf(record.mealType).key,
                name = name, brand = null, quantity = 1.0, unit = "serving",
                kcal = values["kcal"] ?: 0.0, protein_g = values["protein_g"] ?: 0.0, carbs_g = values["carbs_g"] ?: 0.0,
                fat_g = values["fat_g"] ?: 0.0, fiber_g = values["fiber_g"],
                nutrients = Json.encodeToString(values.filterKeys { NutrientCatalog[it]?.core == false }),
                confidence = "high", note = null, source = "manual", proposal_message_id = null, status = "synced",
                hc_record_id = record.metadata.id, hc_version = record.metadata.clientRecordVersion.coerceAtLeast(1),
                synced_at = now, created_at = now, updated_at = now,
            )
        }
        return OrphanRecord(record.metadata.id, name, record.startTime.atZone(zone), values["kcal"], entry)
    }
}
