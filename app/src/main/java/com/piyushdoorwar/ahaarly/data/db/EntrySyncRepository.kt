package com.piyushdoorwar.ahaarly.data.db

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.piyushdoorwar.ahaarly.core.telemetry.WriteAuditSummary
import com.piyushdoorwar.ahaarly.core.health.HealthConnectBusy
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import com.piyushdoorwar.ahaarly.core.health.NutritionRetryOperation
import com.piyushdoorwar.ahaarly.core.model.NutritionRules
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import kotlinx.coroutines.flow.Flow
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class EntrySyncRepository internal constructor(
    private val dao: DayDao, private val gateway: HealthSyncGateway, private val preferences: Flow<Settings>,
    private val drinks: DrinkRepository,
    private val packagedApproval: suspend (FoodEntry) -> FoodEntry = { it },
    private val startWriteAudit: () -> (WriteAuditSummary) -> Unit = { {} },
) {
    constructor(dao: DayDao, gateway: HealthSyncGateway, settings: SettingsStore, drinks: DrinkRepository,
        packagedApproval: suspend (FoodEntry) -> FoodEntry = { it },
        startWriteAudit: () -> (WriteAuditSummary) -> Unit = { {} }) :
        this(dao, gateway, settings.values, drinks, packagedApproval, startWriteAudit)

    private val mutex = Mutex()

    suspend fun approve(
        reviewed: List<FoodEntry>,
        drinkRows: List<DrinkEntry>,
        zone: ZoneId,
        canRead: (LocalDate) -> Boolean,
        linkedDrinks: List<DrinkEntry> = emptyList(),
        onLocalSaved: suspend () -> Unit = {},
    ): Boolean = mutex.withLock {
        val messageId = (reviewed.firstOrNull()?.proposal_message_id ?: drinkRows.firstOrNull()?.proposalMessageId)
            ?: return@withLock false
        val message = dao.message(messageId) ?: return@withLock false
        if (message.proposal_resolution != null) return@withLock false
        // HC-07: a repeated or stale confirmation cannot write any part of the old review again.
        if (reviewed.any { it.status != "proposed" || dao.entry(it.id) != it } ||
            drinkRows.any { it.proposalMessageId != messageId || !drinks.isCurrentProposal(it) } ||
            reviewed.any { it.proposal_message_id != messageId }) return@withLock false
        val edits = reviewed.mapNotNull { row -> row.editOriginal()?.let { original ->
            ReviewedFoodEdit(original, row, linkedDrinks.firstOrNull { it.foodEntryId == original.id })
        } }.associateBy { it.proposed.id }
        val autoSave = preferences.first().savePackagedFoods
        val approved = try {
            drinks.approveWithFood(drinkRows, edits.values.toList(), onCommitted = onLocalSaved) {
                if (dao.message(messageId)?.proposal_resolution != null) throw StaleFoodEdit()
                val now = System.currentTimeMillis()
                val withHistory = mutableListOf<FoodEntry>()
                val rows = reviewed.map { row ->
                    check(dao.entry(row.id) == row && row.status == "proposed")
                    check(NutritionRules.violations(row.foodItem()).isEmpty())
                    val edit = edits[row.id]
                    if (edit == null) {
                        val confirmed = row.copy(status = "confirmed", updated_at = now, ingredients = null)
                        if (autoSave) packagedApproval(confirmed) else confirmed
                    }
                    else {
                        val current = dao.entry(edit.original.id)
                        if (!edit.original.matchesEditTarget(current)) throw StaleFoodEdit()
                        withHistory += row.copy(status = EDIT_APPLIED, updated_at = now)
                        requireNotNull(current).confirmedEdit(row, now)
                    }
                }
                dao.updateEntries(rows + withHistory)
                dao.clearChosenAmount(messageId)
                rows
            }
        } catch (_: StaleFoodEdit) {
            dao.resolveProposal(messageId, PROPOSAL_TARGET_CHANGED)
            return@withLock false
        }
        if (approved.isNotEmpty()) sync(approved, zone, canRead)
        true
    }

    suspend fun approveNew(row: FoodEntry, zone: ZoneId, canRead: (LocalDate) -> Boolean,
        onLocalSaved: suspend () -> Unit = {}): Unit = mutex.withLock {
        check(NutritionRules.violations(row.foodItem()).isEmpty())
        val confirmed = row.copy(status = "confirmed", ingredients = null)
        dao.insertEntries(listOf(confirmed))
        onLocalSaved()
        sync(listOf(confirmed), zone, canRead)
    }

    suspend fun approveEdit(
        original: FoodEntry, edited: FoodEntry, reviewedDrink: DrinkEntry?, zone: ZoneId, canRead: (LocalDate) -> Boolean,
        onLocalSaved: () -> Unit = {},
    ): Unit = mutex.withLock {
        val confirmed = original.confirmedEdit(edited, System.currentTimeMillis())
        drinks.editWithFood(original, edited, reviewedDrink, onCommitted = onLocalSaved) {
            check(original.id == edited.id && dao.entry(original.id) == original && original.isLogged())
            check(NutritionRules.violations(edited.foodItem()).isEmpty())
            dao.updateEntries(listOf(confirmed))
        }
        sync(listOf(confirmed), zone, canRead)
    }

    /** HC-21: the entry takes the reviewed values Health Connect already has, so nothing is written there. False when it changed. */
    internal suspend fun adoptHealthValues(original: FoodEntry, reviewed: FoodEntry): Boolean = mutex.withLock {
        check(original.id == reviewed.id && NutritionRules.violations(reviewed.foodItem()).isEmpty())
        if (dao.entry(original.id) != original || original.status != "synced") return@withLock false
        val now = System.currentTimeMillis()
        dao.updateEntries(listOf(original.applyLoggedEdit(reviewed).copy(status = "synced", basis = null, catalog_version = null,
            hc_version = maxOf(original.hc_version, reviewed.hc_version), synced_at = now, sync_error = null, updated_at = now)))
        true
    }

    suspend fun syncAfterDrink(row: FoodEntry, zone: ZoneId): Unit = mutex.withLock {
        if (dao.entry(row.id) == row && row.status == "confirmed") sync(listOf(row), zone, canRead = { false })
    }

    /** FL-19: removed on the phone, Undo still open; retries and the HC-20 count leave these alone. */
    private val waiting = MutableStateFlow<Set<String>>(emptySet())
    internal val waitingForUndo = waiting.asStateFlow()

    /**
     * FL-19: the entry and its drink leave the log in one local transaction. Health Connect hears nothing until
     * [finishRemoval], so [undoRemoval] never has to write there (CF-11). Null when it was already gone.
     */
    internal suspend fun removeLocally(reviewed: FoodEntry, linked: DrinkEntry?): RemovedLogEntry? =
        removeLocally(listOf(reviewed to linked)).firstOrNull()

    /** FL-20: a whole meal the same way, all or nothing. Entries that were already gone are left out. */
    internal suspend fun removeLocally(reviewed: List<Pair<FoodEntry, DrinkEntry?>>): List<RemovedLogEntry> = mutex.withLock {
        val present = reviewed.filter { (row, _) -> validateLogRemovalSnapshot(row, dao.entry(row.id)) }
        if (present.isEmpty()) return@withLock emptyList()
        val pending = present.map { (row, _) -> row.copy(status = "pending_delete", sync_error = null) }
        val ids = present.map { it.first.id }.toSet()
        // Before the rows change, so no list or retry sees them unprotected.
        waiting.update { it + ids }
        try {
            val drinkRows = drinks.removeFoodsLocally(present) {
                if (present.any { (row, _) -> dao.entry(row.id) != row }) throw StaleLogRemoval()
                dao.updateEntries(pending)
            }
            present.mapIndexed { index, (row, _) -> RemovedLogEntry(row, pending[index], drinkRows[index]) }
        } catch (e: Throwable) {
            waiting.update { it - ids }
            throw e
        }
    }

    internal suspend fun undoRemoval(removed: RemovedLogEntry): Boolean = undoRemoval(listOf(removed))

    /** Same IDs, values, versions and sync states, in one local transaction. False, with nothing changed, when any row changed meanwhile. */
    internal suspend fun undoRemoval(removed: List<RemovedLogEntry>): Boolean = mutex.withLock {
        try {
            drinks.undoRemovals(removed.mapNotNull { it.drink }) {
                removed.all { dao.entry(it.original.id) == it.pending }.also { same -> if (same) dao.updateEntries(removed.map { it.original }) }
            }
        } finally { waiting.update { ids -> ids - removed.map { it.original.id }.toSet() } }
    }

    /** The wait is over: the reason Health Connect could not be told, or null. */
    internal suspend fun finishRemoval(removed: RemovedLogEntry): String? = mutex.withLock {
        try {
            removed.drink?.let { drinks.finishRemoval(it) }
            if (dao.entry(removed.pending.id) == removed.pending) sendRemoval(removed.pending) else null
        } finally { waiting.update { it - removed.original.id } } // Last, so the row never flashes as pending.
    }

    /**
     * FL-20: the reviewed move of a meal. All rows change on the phone or none does; then each is written on
     * its own, so one that Health Connect refuses does not stop the others.
     */
    internal suspend fun approveMove(edits: List<ReviewedFoodEdit>, zone: ZoneId, canRead: (LocalDate) -> Boolean,
        onLocalSaved: () -> Unit = {}): Unit = mutex.withLock {
        val now = System.currentTimeMillis()
        val rows = edits.map { it.original.confirmedEdit(it.proposed, now) }
        drinks.approveWithFood(emptyList(), edits, onCommitted = { onLocalSaved() }) {
            edits.forEach { edit ->
                if (edit.original.id != edit.proposed.id || !edit.original.isLogged() || dao.entry(edit.original.id) != edit.original) throw StaleFoodEdit()
                check(NutritionRules.violations(edit.proposed.foodItem()).isEmpty())
            }
            dao.updateEntries(rows)
        }
        rows.forEach { sync(listOf(it), zone, canRead) }
    }

    suspend fun delete(reviewed: FoodEntry, linked: DrinkEntry?, onLocalRemoved: () -> Unit = {}): String? =
        mutex.withLock { deleteReviewed(reviewed, linked, onLocalRemoved) }

    private suspend fun deleteReviewed(reviewed: FoodEntry, linked: DrinkEntry?, onLocalRemoved: () -> Unit = {}): String? {
        val current = dao.entry(reviewed.id)
        if (!validateLogRemovalSnapshot(reviewed, current)) {
            onLocalRemoved()
            return null
        }
        requireNotNull(current)
        val pending = current.copy(status = "pending_delete", sync_error = null)
        drinks.removeFood(current, linked, onCommitted = onLocalRemoved) {
            if (dao.entry(current.id) != current) throw StaleLogRemoval()
            dao.updateEntries(listOf(pending))
        }
        return sendRemoval(pending)
    }

    private suspend fun sendRemoval(pending: FoodEntry): String? {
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
            val reason = when (e) {
                is SecurityException -> "Health Connect permission not granted"
                is HealthConnectBusy -> HealthConnectBusy.MESSAGE
                else -> "Couldn't remove from Health Connect"
            }
            dao.updateEntries(listOf(pending.copy(sync_error = reason)))
            reason
        }
    }

    /** HC-22: throws [HealthConnectBusy] once the rows say so, so nothing more is asked of Health Connect. */
    suspend fun retry(day: LocalDate, zone: ZoneId, canRead: (LocalDate) -> Boolean) = mutex.withLock {
        val rows = dao.entries(day.toString()).filter { it.id !in waiting.value }
        val pending = rows.filter { NutritionRetrySelection.operation(it.status) == NutritionRetryOperation.WRITE }
        if (pending.isNotEmpty() && !sync(pending, zone, canRead, reconcileFirst = true)) throw HealthConnectBusy()
        rows.filter { NutritionRetrySelection.operation(it.status) == NutritionRetryOperation.DELETE }
            .forEach { if (deleteReviewed(it, null) == HealthConnectBusy.MESSAGE) throw HealthConnectBusy() }
    }

    suspend fun retryEntry(id: String, zone: ZoneId, canRead: (LocalDate) -> Boolean): Unit = mutex.withLock {
        val entry = dao.entry(id)?.takeIf {
            NutritionRetrySelection.operation(it.status) == NutritionRetryOperation.WRITE
        } ?: return@withLock
        val confirmed = entry.copy(status = "confirmed", sync_error = null)
        if (confirmed != entry) dao.updateEntries(listOf(confirmed))
        sync(listOf(confirmed), zone, canRead, reconcileFirst = true)
    }

    /** False when Health Connect said it is busy. */
    private suspend fun sync(
        entries: List<FoodEntry>,
        zone: ZoneId,
        canRead: (LocalDate) -> Boolean,
        reconcileFirst: Boolean = false,
    ): Boolean {
        val items = entries.map(FoodEntry::foodItem)
        val publishAudit = startWriteAudit()
        val targetIds = entries.map { it.id }.toSet()
        val observed = mutableMapOf<String, Boolean>()
        fun reportAudit() {
            val summary = WriteAuditSummary(observed.size, observed.values.count { it }, targetIds.size - observed.size)
            summary.sanitized()?.let { runCatching { publishAudit(it) } }
        }
        val now = System.currentTimeMillis()
        if (gateway.availability() != HealthConnectGateway.Availability.AVAILABLE) {
            applyIfCurrent(entries, entries.map { it.failed("Health Connect is unavailable") })
            reportAudit()
            return true
        }
        var reconciled = emptyMap<String, FoodEntry>()
        val updated = try {
            val grants = gateway.grantedPermissions()
            if (gateway.writePermission !in grants) {
                entries.map { it.failed("Health Connect permission not granted") }
            } else {
                val today = DayBoundary.dayOf(Instant.ofEpochMilli(now), zone)
                val limit = com.piyushdoorwar.ahaarly.core.lookup.Lookups.legacyHistoryLimit(grants, today)
                val days = if (gateway.readPermission in grants) entries.map { LocalDate.parse(it.date) }
                    .distinct().filter { (limit == null || it >= limit) && canRead(it) } else emptyList()
                suspend fun ownRecords(readDays: List<LocalDate>): Map<String?, androidx.health.connect.client.records.NutritionRecord> {
                    val records = readDays.flatMap { day ->
                        if (!canRead(day)) return@flatMap emptyList()
                        gateway.readRange(
                            DayBoundary.startOf(day, zone).toInstant(),
                            DayBoundary.endExclusive(day, zone).toInstant(),
                        )
                    }.filter { it.metadata.dataOrigin.packageName == gateway.ownPackageName }
                    // Count distinct persisted IDs in the same observed snapshot only.
                    // Repeated rows, foreign records, blank IDs and absent reads are not proof.
                    val snapshot = observedNutritionIdentities(targetIds,
                        records.map { it.metadata.clientRecordId to it.metadata.id })
                    for ((id, duplicate) in snapshot) observed[id] = observed[id] == true || duplicate
                    return records.associateBy { it.metadata.clientRecordId }
                }

                // RSI-05: a prior write may have committed even if its response was lost.
                // Only a matching owned ID, version and payload can prove completion.
                val existing = if (reconcileFirst && days.isNotEmpty()) {
                    try { ownRecords(days) }
                    catch (e: CancellationException) { throw e }
                    catch (e: HealthConnectBusy) { throw e }
                    catch (_: Exception) { emptyMap() } // HC-06 permits replay with the same ID/version.
                } else emptyMap()
                reconciled = entries.mapNotNull { entry ->
                    if (observed[entry.id] == true)
                        return@mapNotNull entry.id to entry.failed("Multiple Health Connect records share this entry identity; review before retrying")
                    val found = existing[entry.id] ?: return@mapNotNull null
                    if (found.metadata.clientRecordVersion < entry.hc_version) return@mapNotNull null
                    val result = if (NutritionRecordMapper.receiptMatches(entry.foodItem(), found)) {
                        entry.copy(status = "synced",
                            hc_record_id = found.metadata.id.takeIf { it.isNotBlank() } ?: entry.hc_record_id,
                            hc_version = maxOf(entry.hc_version, found.metadata.clientRecordVersion),
                            synced_at = now, sync_error = null, updated_at = now)
                    } else entry.failed("Conflicting Health Connect record; review before retrying")
                    entry.id to result
                }.toMap()
                val pending = entries.filter { it.id !in reconciled }
                val ids = if (pending.isEmpty()) emptyList() else gateway.write(pending.map(FoodEntry::foodItem))
                val pendingIds = pending.mapIndexed { index, entry -> entry.id to ids.getOrNull(index) }.toMap()
                val pendingDays = days.filter { day -> pending.any { it.date == day.toString() } }
                val records = if (pendingDays.isEmpty()) emptyMap() else ownRecords(pendingDays)
                entries.mapIndexed { index, entry ->
                    reconciled[entry.id]?.let { return@mapIndexed it }
                    val found = records[entry.id]
                    if (observed[entry.id] == true) {
                        entry.failed("Multiple Health Connect records share this entry identity; review before retrying")
                    } else if (LocalDate.parse(entry.date) in days && canRead(LocalDate.parse(entry.date)) &&
                        (found == null || !NutritionRecordMapper.coreMatches(items[index], found))) {
                        entry.failed("The Health Connect record did not match the approved values")
                    } else {
                        entry.copy(
                            status = "synced",
                            hc_record_id = found?.metadata?.id ?: pendingIds[entry.id],
                            hc_version = maxOf(entry.hc_version, found?.metadata?.clientRecordVersion ?: entry.hc_version),
                            synced_at = now,
                            sync_error = null,
                            updated_at = now,
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: HealthConnectBusy) {
            // HC-22: not a failure of the entries; they wait as saved on this phone.
            entries.map { reconciled[it.id] ?: it.copy(status = "confirmed", sync_error = HealthConnectBusy.MESSAGE, updated_at = now) }
        } catch (_: SecurityException) {
            entries.map { reconciled[it.id] ?: it.failed("Health Connect permission not granted") }
        } catch (_: Exception) {
            entries.map { reconciled[it.id] ?: it.failed("Couldn't sync with Health Connect") }
        }
        applyIfCurrent(entries, updated)
        reportAudit()
        return updated.none { it.sync_error == HealthConnectBusy.MESSAGE }
    }

    private suspend fun applyIfCurrent(previous: List<FoodEntry>, updated: List<FoodEntry>) {
        for ((before, after) in previous.zip(updated)) dao.replaceSyncResult(
            id = before.id, version = before.hc_version, expectedStatus = before.status, status = after.status,
            recordId = after.hc_record_id, syncedAt = after.synced_at, error = after.sync_error, updatedAt = after.updated_at,
        )
    }

    private fun FoodEntry.failed(message: String): FoodEntry =
        copy(status = "sync_failed", sync_error = message, updated_at = System.currentTimeMillis())
}

/** FL-19: an entry removed on the phone, with what puts it back. */
internal data class RemovedLogEntry(val original: FoodEntry, val pending: FoodEntry, val drink: RemovedDrink?)

/** FL-17: never remove a changed or unconfirmed entry based on an older review. */
internal class StaleLogRemoval : IllegalStateException()

internal fun validateLogRemovalSnapshot(reviewed: FoodEntry, current: FoodEntry?): Boolean {
    if (current == null) return false
    if (current != reviewed || (!current.isLogged() && current.status != "pending_delete")) throw StaleLogRemoval()
    return true
}

/** A snapshot proves duplication only when distinct persisted IDs coexist for one expected client ID. */
internal fun observedNutritionIdentities(targets: Set<String>, ownedRecords: List<Pair<String?, String>>): Map<String, Boolean> =
    ownedRecords.mapNotNull { (clientId, persistedId) ->
        if (clientId != null && clientId in targets && persistedId.isNotBlank()) clientId to persistedId else null
    }.groupBy({ it.first }, { it.second }).mapValues { (_, ids) -> ids.toSet().size > 1 }
