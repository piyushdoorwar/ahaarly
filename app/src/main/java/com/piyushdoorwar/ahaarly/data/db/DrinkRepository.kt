package com.piyushdoorwar.ahaarly.data.db

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.telemetry.WriteAuditSummary
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.health.DrinkReceiptDecision
import com.piyushdoorwar.ahaarly.health.classifyDrinkReceipt
import java.time.ZoneOffset
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.core.chat.ChosenAmount
import com.piyushdoorwar.ahaarly.core.chat.LoggedAmount
import com.piyushdoorwar.ahaarly.core.model.MyFood
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val DRINK_PROPOSED = "proposed"
internal const val DRINK_LOCAL = "local"
internal const val DRINK_PENDING = "pending"
internal const val DRINK_SYNCED = "synced"
internal const val DRINK_DELETING = "pending_delete"

fun DrinkEntry.isLoggedDrink(): Boolean = status != DRINK_PROPOSED && status != DRINK_DELETING

/** LK-19 / DH-16: notify the UI after Room commits, before any Health Connect work. */
internal suspend fun afterDrinkLocalCommit(onCommitted: suspend () -> Unit, sync: suspend () -> Unit) {
    onCommitted()
    sync()
}

/** FL-19, DH-51: a drink removed on the phone: as it was, and the row now waiting to leave Health Connect, if any. */
internal data class RemovedDrink(val original: DrinkEntry, val pending: DrinkEntry?)

class DrinkRepository internal constructor(
    private val database: AhaarlyDatabase,
    private val health: HealthSyncGateway,
    private val preferences: Flow<Settings>,
    private val startWriteAudit: () -> (WriteAuditSummary) -> Unit = { {} },
) {
    constructor(database: AhaarlyDatabase, health: HealthSyncGateway, settings: SettingsStore,
        startWriteAudit: () -> (WriteAuditSummary) -> Unit = { {} }) :
        this(database, health, settings.values, startWriteAudit)

    private val dao = database.drinkDao()
    private val mutex = Mutex()

    internal suspend fun isCurrentProposal(row: DrinkEntry): Boolean =
        row.status == DRINK_PROPOSED && dao.entry(row.id) == row

    /**
     * [turn] writes the chat turn of a newly added drink (DH-46) and returns its reply id. It runs in
     * the drink's transaction, so both are stored or neither is, and a repeated Save adds nothing (DH-47).
     */
    suspend fun save(entry: DrinkEntry, turn: (suspend (DrinkEntry) -> String)? = null,
        onLocalSaved: () -> Unit = {}): FoodEntry? = mutex.withLock {
        require(validDrinkMl(entry.volumeMl) && entry.label.isNotBlank() && entry.consumedAt <= Instant.now().toEpochMilli())
        val syncEnabled = preferences.first().hydrationSync
        val (saved, changedFood) = database.withTransaction {
            val current = dao.entry(entry.id)
            if (turn != null && current != null) return@withTransaction current to null
            check(current == null || (current.isLoggedDrink() && current.syncVersion == entry.syncVersion))
            val added = if (current == null) entry.copy(status = if (syncEnabled) DRINK_PENDING else DRINK_LOCAL) else null
            val saved = if (added == null) editedDrink(requireNotNull(current), entry, syncEnabled)
                else turn?.let { added.copy(proposalMessageId = it(added)) } ?: added
            val food = current?.foodEntryId?.let { database.dayDao().entry(it) }
            val changed = food?.takeIf { it.date != saved.date || it.eaten_at != saved.consumedAt ||
                it.eaten_at_offset != saved.offsetSeconds }?.let {
                check(it.isLogged())
                it.copy(date = saved.date, eaten_at = saved.consumedAt, eaten_at_offset = saved.offsetSeconds,
                    status = "confirmed", hc_version = it.hc_version + 1, updated_at = System.currentTimeMillis())
                    .also { row -> database.dayDao().updateEntries(listOf(row)) }
            }
            if (current == null) dao.insert(saved) else dao.update(saved)
            saved to changed
        }
        afterDrinkLocalCommit(onLocalSaved) {
            if (saved.status == DRINK_PENDING && syncEnabled) sync(saved)
        }
        changedFood
    }

    private fun editedDrink(original: DrinkEntry, edited: DrinkEntry, syncEnabled: Boolean): DrinkEntry {
        require(validDrinkMl(edited.volumeMl) && edited.consumedAt <= Instant.now().toEpochMilli())
        return edited.copy(
            status = when {
                original.status == DRINK_PROPOSED -> DRINK_PROPOSED
                syncEnabled || original.mayBeSynced -> DRINK_PENDING
                else -> DRINK_LOCAL
            },
            syncVersion = original.syncVersion + 1,
            mayBeSynced = original.mayBeSynced,
            syncError = null,
        )
    }

    suspend fun editWithFood(original: FoodEntry, edited: FoodEntry, reviewed: DrinkEntry?,
        onCommitted: () -> Unit = {}, commitFood: suspend () -> Unit) =
        mutex.withLock {
            val enabled = preferences.first().hydrationSync
            val changed = database.withTransaction {
                val current = dao.linked(original.id)?.takeUnless { it.status == DRINK_DELETING }
                check(current == reviewed)
                commitFood()
                val revised = current?.withFoodEdit(original, edited)?.takeUnless { it == current }
                revised?.let { editedDrink(requireNotNull(current), it, enabled).also { row -> dao.update(row) } }
            }
            afterDrinkLocalCommit(onCommitted) {
                if (changed?.status == DRINK_PENDING && enabled) sync(changed)
            }
        }

    /** FL-19: drinks removed on the phone whose Undo is still open; no retry may send them. */
    private val waiting = MutableStateFlow<Set<String>>(emptySet())
    internal val waitingForUndo = waiting.asStateFlow()

    /** FL-19, FL-20: each food's drink goes with it, all in one transaction; nothing is sent until [finishRemoval]. */
    internal suspend fun removeFoodsLocally(foods: List<Pair<FoodEntry, DrinkEntry?>>, commitFoods: suspend () -> Unit): List<RemovedDrink?> =
        mutex.withLock {
            val removed = database.withTransaction {
                val linked = foods.map { (original, reviewed) ->
                    dao.linked(original.id)?.takeUnless { it.status == DRINK_DELETING }.also { if (it != reviewed) throw StaleLogRemoval() }
                }
                commitFoods()
                linked.map { drink -> drink?.let { RemovedDrink(it, removeLocal(it)) } }
            }
            waiting.update { ids -> ids + removed.mapNotNull { it?.pending?.id } }
            removed
        }

    /** DH-51: the same for a drink on its own. Null when it changed or has gone. */
    internal suspend fun removeLocally(entry: DrinkEntry): RemovedDrink? = mutex.withLock {
        val current = dao.entry(entry.id) ?: return@withLock null
        if (current.syncVersion != entry.syncVersion || !current.isLoggedDrink()) return@withLock null
        RemovedDrink(current, removeLocal(current)).also { removed -> removed.pending?.let { row -> waiting.update { it + row.id } } }
    }

    /** Puts the row back as it was, with [commitFood] in the same transaction. False when it changed meanwhile. */
    internal suspend fun undoRemoval(removed: RemovedDrink): Boolean = undoRemovals(listOf(removed)) { true }

    /** FL-20: every row of [removed] or none. */
    internal suspend fun undoRemovals(removed: List<RemovedDrink>, commitFoods: suspend () -> Boolean): Boolean = mutex.withLock {
        val undone = database.withTransaction {
            if (removed.any { dao.entry(it.original.id) != it.pending }) return@withTransaction false
            if (!commitFoods()) return@withTransaction false
            removed.forEach {
                if (it.pending == null) check(dao.insert(it.original) != -1L) else dao.update(it.original)
            }
            true
        }
        waiting.update { ids -> ids - removed.map { it.original.id }.toSet() }
        undone
    }

    /** The wait is over: the Health Connect removal runs as any other (HC-10). */
    internal suspend fun finishRemoval(removed: RemovedDrink) = mutex.withLock {
        val pending = removed.pending ?: return@withLock
        try {
            if (dao.entry(pending.id) == pending && preferences.first().hydrationSync) sync(pending)
        } finally { waiting.update { it - pending.id } }
    }

    suspend fun removeFood(original: FoodEntry, reviewed: DrinkEntry?,
        onCommitted: () -> Unit = {}, commitFood: suspend () -> Unit) =
        mutex.withLock {
            val enabled = preferences.first().hydrationSync
            val pending = database.withTransaction {
                val linked = dao.linked(original.id)?.takeUnless { it.status == DRINK_DELETING }
                if (linked != reviewed) throw StaleLogRemoval()
                commitFood()
                linked?.let { removeLocal(it) }
            }
            afterDrinkLocalCommit(onCommitted) {
                if (pending != null && enabled) sync(pending)
            }
        }

    suspend fun removeProposalFood(id: String, commitFood: suspend () -> Unit) = mutex.withLock {
        database.withTransaction {
            dao.linked(id)?.takeIf { it.status == DRINK_PROPOSED }?.let { dao.delete(it.id) }
            commitFood()
        }
    }

    /** DH-13: commit both parts of a drink in one local transaction before any sync. */
    internal suspend fun <T> approveWithFood(
        entries: List<DrinkEntry>, edits: List<ReviewedFoodEdit>, onCommitted: suspend () -> Unit = {}, commitFood: suspend () -> T,
    ): T = mutex.withLock {
        val enabled = preferences.first().hydrationSync
        val (result, approved) = database.withTransaction {
            val foodResult = commitFood()
            val drinks = entries.map { row ->
                check(dao.entry(row.id) == row && row.status == DRINK_PROPOSED && validDrinkMl(row.volumeMl))
                row.foodEntryId?.let { id ->
                    val food = database.dayDao().entry(id)
                    check(food != null && food.isLogged() && food.date == row.date && food.eaten_at == row.consumedAt)
                }
                row.copy(status = if (enabled) DRINK_PENDING else DRINK_LOCAL).also { dao.update(it) }
            }
            val revised = edits.mapNotNull { edit ->
                val linked = dao.linked(edit.original.id)?.takeIf(DrinkEntry::isLoggedDrink)
                if (linked?.editValues() != edit.drink?.editValues()) throw StaleFoodEdit()
                val changed = linked?.withFoodEdit(edit.original, edit.proposed)?.takeUnless { it == linked }
                changed?.let { editedDrink(requireNotNull(linked), it, enabled).also { row -> dao.update(row) } }
            }
            foodResult to (drinks + revised)
        }
        onCommitted()
        if (enabled) approved.forEach { sync(it) }
        result
    }

    /** CF-04a: only the opened pending snapshot may be changed; never sync a proposal. */
    internal suspend fun editProposalFood(original: FoodEntry, updated: FoodEntry?,
        commitFood: suspend () -> Unit) = mutex.withLock {
        database.withTransaction { editOneProposalFood(original, updated, commitFood) }
    }

    /** CF-15: the same edit for every row in one transaction; one stale row leaves them all as they were. */
    internal suspend fun changeProposalMeal(rows: List<FoodEntry>, meal: String, now: Long) = mutex.withLock {
        database.withTransaction {
            rows.filter { it.edit_snapshot == null && it.meal_type != meal }.forEach { original ->
                editOneProposalFood(original, original.copy(meal_type = meal)) {
                    database.dayDao().updateEntries(listOf(original.copy(meal_type = meal, updated_at = now)))
                }
            }
        }
    }

    /**
     * CF-22: an amount chip on a Select food card. The food, every nutrient and its linked drink change together,
     * always from the amount the card opened with. An unsupported volume is kept so the card can say so; Save stays blocked.
     */
    internal suspend fun setChosenScale(original: FoodEntry, scale: Double, now: Long) = mutex.withLock {
        database.withTransaction {
            val day = database.dayDao()
            val message = requireSelectFood(original)
            val linked = openLinked(original)
            val off = if (linked == null) switchedOff(original) else null
            val next = original.chosenAmount(day.action(chosenAmountId(original.id))).withDrink((linked ?: off)?.volumeMl).at(scale)
            day.updateEntries(listOf(original.withAmount(next, now)))
            val volume = next.shownDrinkMl
            if (linked != null && volume != null && volume != linked.volumeMl)
                dao.update(linked.copy(volumeMl = volume, syncVersion = linked.syncVersion + 1))
            if (off != null && volume != null) saveSwitchedOff(off.copy(volumeMl = volume))
            day.saveChosenAmount(ChatActionRow(chosenAmountId(original.id), message, CHOSEN_AMOUNT,
                Json.encodeToString(next)))
        }
    }

    /**
     * CF-22, CF-23: an edit applied to a Select food card. The amount it opened with stays its 1x. [typed] are the
     * figures typed in this edit; they are remembered so a later change of amount scales them. [food] is null once the saved food was deleted.
     */
    internal suspend fun editChosenFood(original: FoodEntry, updated: FoodEntry, typed: Set<String>, food: MyFood?,
        now: Long) = mutex.withLock {
        database.withTransaction {
            val day = database.dayDao()
            val message = requireSelectFood(original)
            check(updated.id == original.id && updated.status == "proposed" && updated.proposal_message_id == message)
            val linked = openLinked(original)
            val off = if (linked == null) switchedOff(original) else null
            val drinkNow = linked ?: off
            val revised = drinkNow?.withFoodEdit(original, updated)?.let { drink ->
                ChosenAmount.drinkMl(food, drinkNow.volumeMl, LoggedAmount(original.quantity, original.unit),
                    LoggedAmount(updated.quantity, updated.unit))?.let { drink.copy(volumeMl = it) } ?: drink
            }
            if (linked != null && revised != null && revised != linked) dao.update(revised.copy(syncVersion = linked.syncVersion + 1))
            if (off != null && revised != null) saveSwitchedOff(revised)
            if (updated.copy(updated_at = original.updated_at) != original) {
                val next = original.chosenAmount(day.action(chosenAmountId(original.id))).withDrink(drinkNow?.volumeMl)
                    .edited(food, LoggedAmount(original.quantity, original.unit), LoggedAmount(updated.quantity, updated.unit),
                        updated.foodItem().allValues(), typed)
                    .withDrink(revised?.volumeMl)
                day.saveChosenAmount(ChatActionRow(chosenAmountId(original.id), message, CHOSEN_AMOUNT, Json.encodeToString(next)))
            }
            day.updateEntries(listOf(updated.copy(updated_at = now)))
        }
    }

    private suspend fun requireSelectFood(original: FoodEntry): String {
        val message = original.proposal_message_id?.let { database.dayDao().message(it) }
        requireCurrentProposal(original, database.dayDao().entry(original.id), message)
        check(requireNotNull(message).isSelectFoodReply() && original.edit_snapshot == null)
        return message.id
    }

    private suspend fun openLinked(original: FoodEntry): DrinkEntry? = dao.linked(original.id)?.also {
        if (it.status != DRINK_PROPOSED || it.proposalMessageId != original.proposal_message_id) throw StaleProposalEdit()
    }

    /** DH-36: the drink this unsaved food would have again if its switch were turned On. */
    private suspend fun switchedOff(food: FoodEntry): DrinkEntry? =
        database.dayDao().action(hydrationOffId(food.id))?.switchedOffDrink()

    private suspend fun saveSwitchedOff(drink: DrinkEntry) {
        val food = drink.foodEntryId ?: return
        val message = drink.proposalMessageId ?: return
        database.dayDao().saveHydrationOff(ChatActionRow(hydrationOffId(food), message, HYDRATION_OFF, Json.encodeToString(drink)))
    }

    private suspend fun editOneProposalFood(original: FoodEntry, updated: FoodEntry?, commitFood: suspend () -> Unit) {
        val day = database.dayDao()
        requireCurrentProposal(original, day.entry(original.id), original.proposal_message_id?.let { day.message(it) })
        val linked = openLinked(original)
        if (updated != null) {
            check(updated.id == original.id && updated.status == "proposed" &&
                updated.proposal_message_id == original.proposal_message_id)
            val revised = linked?.withFoodEdit(original, updated)
            if (linked != null && revised != null && revised != linked)
                dao.update(editedDrink(linked, revised, false))
            if (linked == null) switchedOff(original)?.let { saveSwitchedOff(it.withFoodEdit(original, updated)) }
        } else {
            day.deleteActions(listOf(chosenAmountId(original.id), hydrationOffId(original.id)))
            if (linked != null) dao.delete(linked.id)
        }
        commitFood()
    }

    suspend fun updateProposalDrink(original: DrinkEntry, updated: DrinkEntry) = mutex.withLock {
        database.withTransaction {
            requireCurrentProposal(original, dao.entry(original.id),
                original.proposalMessageId?.let { database.dayDao().message(it) })
            check(updated.id == original.id && updated.foodEntryId == original.foodEntryId &&
                updated.proposalMessageId == original.proposalMessageId && updated.status == DRINK_PROPOSED &&
                validDrinkMl(updated.volumeMl) && updated.consumedAt <= Instant.now().toEpochMilli())
            // A linked drink inherits the food's time and day, not editable independent values.
            if (original.foodEntryId != null) {
                val food = database.dayDao().entry(original.foodEntryId)
                if (food == null || food.date != updated.date || food.eaten_at != updated.consumedAt ||
                    food.eaten_at_offset != updated.offsetSeconds) throw StaleProposalEdit()
            }
            dao.update(updated)
        }
    }

    /** DH-39: the user turned Count in hydration On for a proposed food; the drink joins the same proposal. */
    suspend fun addProposalFluid(food: FoodEntry, volumeMl: Double) = mutex.withLock {
        database.withTransaction {
            val day = database.dayDao()
            val current = day.entry(food.id)
            if (current == null || current != food || current.status != "proposed" || dao.linked(food.id) != null ||
                food.proposal_message_id == null || day.message(food.proposal_message_id) == null) throw StaleProposalEdit()
            // CF-24: a switched-off volume that a chip took out of range comes back as it is, so the card can say so.
            require(validDrinkMl(volumeMl) || volumeMl == switchedOff(food)?.volumeMl)
            day.deleteActions(listOf(hydrationOffId(food.id)))
            dao.insert(DrinkEntry(com.piyushdoorwar.ahaarly.core.model.RecordIds.new(), food.date, food.eaten_at,
                food.eaten_at_offset, food.name, false, volumeMl, food.id, food.proposal_message_id, DRINK_PROPOSED))
        }
    }

    suspend fun removeProposalDrink(row: DrinkEntry) = mutex.withLock {
        database.withTransaction {
            requireCurrentProposal(row, dao.entry(row.id), row.proposalMessageId?.let { database.dayDao().message(it) })
            dao.delete(row.id)
            // CF-24b: the card keeps the Off choice and its volume, also after a restart and in a backup.
            saveSwitchedOff(row)
        }
    }

    suspend fun retry(id: String): Unit = mutex.withLock {
        val row = dao.entry(id)?.takeIf { it.id !in waiting.value } ?: return@withLock
        if (row.status in setOf(DRINK_PENDING, DRINK_DELETING) && preferences.first().hydrationSync)
            sync(row, reconcileFirst = true)
    }

    suspend fun delete(entry: DrinkEntry) = mutex.withLock {
        val current = dao.entry(entry.id) ?: return@withLock
        if (current.syncVersion != entry.syncVersion || current.status == DRINK_PROPOSED) return@withLock
        val pending = removeLocal(current)
        if (pending != null && preferences.first().hydrationSync) sync(pending)
    }

    private suspend fun removeLocal(current: DrinkEntry): DrinkEntry? {
        if (!current.mayBeSynced) {
            dao.delete(current.id)
            return null
        }
        return current.copy(status = DRINK_DELETING, foodEntryId = null, syncError = null).also { dao.update(it) }
    }

    suspend fun reviewedExisting(entries: List<DrinkEntry>) = mutex.withLock {
        for (reviewed in entries) {
            if (!preferences.first().hydrationSync) break
            val current = dao.entry(reviewed.id)?.takeIf { it.id !in waiting.value } ?: continue
            if (current.syncVersion != reviewed.syncVersion || current.status != reviewed.status ||
                current.status !in setOf(DRINK_LOCAL, DRINK_PENDING, DRINK_DELETING)
            ) continue
            val pending = current.copy(
                status = if (current.status == DRINK_DELETING) DRINK_DELETING else DRINK_PENDING,
                syncError = null,
            )
            dao.update(pending)
            sync(pending, reconcileFirst = true)
        }
    }

    // Read only on explicit retry/review, with the existing hydration-read opt-in and
    // permission. Keep the dashboard's seven-day read bound; older or unavailable
    // receipts fall back to the existing stable-ID/version upsert.
    private suspend fun reconcileDrink(entry: DrinkEntry, grants: Set<String>,
        observe: (Boolean?) -> Unit): DrinkReceiptDecision {
        if (!entry.mayBeSynced || health.hydrationReadPermission !in grants ||
            DashboardSource.HYDRATION !in preferences.first().dashboardSources
        ) return DrinkReceiptDecision.REPLAY
        val zone = ZoneOffset.ofTotalSeconds(entry.offsetSeconds)
        val day = DayBoundary.dayOf(Instant.ofEpochMilli(entry.consumedAt), zone)
        val today = DayBoundary.dayOf(Instant.now(), zone)
        if (day < today.minusDays(6) || day > today) return DrinkReceiptDecision.REPLAY
        return try {
            val records = health.readHydration(
                DayBoundary.startOf(day, zone).toInstant(),
                DayBoundary.endExclusive(day, zone).toInstant(),
            )
            // Use only the already authorized retry read, never an extra read for telemetry.
            val owned = records.filter { it.metadata.dataOrigin.packageName == health.ownPackageName }
            val duplicate = observedNutritionIdentities(setOf(entry.id),
                owned.map { it.metadata.clientRecordId to it.metadata.id })[entry.id]
            observe(duplicate)
            if (duplicate == true) DrinkReceiptDecision.CONFLICT
            else classifyDrinkReceipt(entry, records, health.ownPackageName)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            DrinkReceiptDecision.REPLAY
        }
    }

    private suspend fun sync(entry: DrinkEntry, reconcileFirst: Boolean = false) {
        // Deletion is not a write-integrity sample. Consent generation is captured before I/O.
        val publishAudit = if (entry.status != DRINK_DELETING) runCatching { startWriteAudit() }.getOrNull() else null
        var observed: Boolean? = null
        var conflict = false
        var reconciled = false
        try {
            val grants = health.grantedPermissions()
            check(health.hydrationWritePermission in grants) {
                "Health Connect hydration write permission is unavailable."
            }
            if (entry.status == DRINK_DELETING) {
                health.deleteDrink(entry.id)
                dao.delete(entry.id)
            } else {
                if (reconcileFirst) {
                    when (reconcileDrink(entry, grants) { observed = it }) {
                        DrinkReceiptDecision.MATCHED -> {
                            dao.update(entry.copy(status = DRINK_SYNCED, syncError = null))
                            reconciled = true
                            return
                        }
                        DrinkReceiptDecision.CONFLICT -> {
                            conflict = true
                            dao.update(entry.copy(syncError = "Conflicting Health Connect record; review before retrying"))
                            return
                        }
                        DrinkReceiptDecision.REPLAY -> Unit
                    }
                }
                val attempted = entry.copy(mayBeSynced = true)
                dao.update(attempted)
                health.writeDrink(attempted)
                dao.update(attempted.copy(status = DRINK_SYNCED, syncError = null))
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val current = dao.entry(entry.id) ?: return
            val message = if (error is IllegalStateException) error.message else null
            dao.update(current.copy(syncError = message ?: "Couldn't update Health Connect."))
        } finally {
            // A successful provider response alone is not a persisted identity observation.
            // An observed older version remains an observation of the pre-replay snapshot only.
            if (publishAudit != null) {
                val summary = WriteAuditSummary(if (observed == null) 0 else 1,
                    if (observed == true) 1 else 0, if (observed == null) 1 else 0,
                    source = "hydration_sync", conflicts = if (conflict) 1 else 0,
                    reconciled = if (reconciled) 1 else 0)
                summary.sanitized()?.let { runCatching { publishAudit(it) } }
            }
        }
    }
}
