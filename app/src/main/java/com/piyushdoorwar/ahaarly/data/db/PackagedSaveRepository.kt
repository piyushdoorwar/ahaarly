package com.piyushdoorwar.ahaarly.data.db

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.barcode.PackagedMatchKind
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.CatalogShareDecision
import com.piyushdoorwar.ahaarly.core.barcode.catalogShareDecision
import com.piyushdoorwar.ahaarly.core.barcode.LabelBarcodeMatch
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.barcode.match
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges
import com.piyushdoorwar.ahaarly.core.barcode.WEB_READER
import com.piyushdoorwar.ahaarly.core.barcode.CATALOG_READER
import com.piyushdoorwar.ahaarly.core.barcode.SaveFromChat
import com.piyushdoorwar.ahaarly.core.barcode.saveFromChatRoute
import com.piyushdoorwar.ahaarly.core.barcode.asUpdateOf
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.barcode.afterReview
import com.piyushdoorwar.ahaarly.core.barcode.withDetails
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import kotlinx.serialization.json.Json

internal const val PACKAGED_SAVE = "packaged_save"
internal const val PACKAGED_SHARE = "packaged_share"
internal fun packagedShareId(entryId: String) = "packaged-share:$entryId"
@Serializable
internal data class PendingPackagedShare(val owner: String, val draft: CatalogDraftSubmission, val createdAt: Long? = null)
internal fun ChatActionRow.packagedShare(): PendingPackagedShare? =
    if (type == PACKAGED_SHARE) runCatching { Json.decodeFromString<PendingPackagedShare>(payload) }.getOrNull() else null
internal fun packagedSaveId(entryId: String) = "packaged:$entryId"

internal fun packagedSaveAction(entryId: String, messageId: String, capture: PackagedSave) =
    ChatActionRow(packagedSaveId(entryId), messageId, PACKAGED_SAVE, Json.encodeToString(capture))
internal fun ChatActionRow.packagedSave(): PackagedSave? =
    if (type == PACKAGED_SAVE) runCatching { Json.decodeFromString<PackagedSave>(payload) }.getOrNull() else null

/** MF-18: the route for one item, with the capture's prefill and the saved food it links to. */
internal data class CaptureOffer(val route: SaveFromChat, val food: MyFood? = null, val existing: FoodReference? = null)

internal enum class RequestedSave { CREATED, MATCHED, DIFFERENT, AMBIGUOUS, REJECTED }

/** PK-07..09: all changes in approve run inside DrinkRepository.approveWithFood's transaction. */
internal class PackagedSaveRepository(private val database: AhaarlyDatabase,
    private val settings: Flow<Settings>? = null, private val appVersion: String? = null) {
    private val dao = database.dayDao()
    private val foods = MyFoodRepository(database)

    suspend fun skip(entryId: String) {
        dao.transitionAction(packagedSaveId(entryId), "ready", "skipped")
    }

    suspend fun details(entryId: String, food: MyFood): Boolean = database.withTransaction {
        val row = openEntry(entryId) ?: return@withTransaction false
        val marker = dao.action(packagedSaveId(entryId)) ?: return@withTransaction false
        if (marker.state != "ready") return@withTransaction false
        val updated = revised(marker.packagedSave() ?: return@withTransaction false, food) ?: return@withTransaction false
        if (dao.updateActionPayload(marker.id, "ready", Json.encodeToString(updated)) != 1) return@withTransaction false
        // PK-10: a receipt can complete the library save after the food has been logged.
        // Reuse the same deduplication, never re-log the entry or touch Health Connect.
        if (row.isLogged()) {
            val linked = approve(row)
            if (linked.my_food_id != row.my_food_id) dao.updateEntries(listOf(linked))
        }
        true
    }

    /** MF-18: reads only what the chat stored; no photo and no Claude call. */
    suspend fun offer(entryId: String): CaptureOffer = database.withTransaction {
        val row = openEntry(entryId) ?: return@withTransaction CaptureOffer(SaveFromChat.ASSISTANT)
        val marker = dao.action(packagedSaveId(entryId))
        val capture = marker?.packagedSave()
        val library = foods.snapshot()
        val linked = library.firstOrNull { it.id == row.my_food_id }
        val route = saveFromChatRoute(capture, marker?.state, linked != null, library)
        // MF-19: a logged entry with a linked drink arrives with Counts in hydration On.
        val drink = database.drinkDao().linked(entryId)?.takeUnless { it.status == "pending_delete" }
        val food = capture?.food?.let { if (drink != null) it.copy(counts_in_hydration = true) else it }
        CaptureOffer(route, linked?.let { food?.asUpdateOf(it.food) } ?: food, linked)
    }

    /** MF-18: an explicit save from the gap editor, deduplicated as PK-09. */
    suspend fun saveRequested(entryId: String, food: MyFood, actionId: String? = null): RequestedSave =
        database.withTransaction {
            val row = openEntry(entryId) ?: return@withTransaction RequestedSave.REJECTED
            val marker = dao.action(packagedSaveId(entryId)) ?: return@withTransaction RequestedSave.REJECTED
            val library = foods.snapshot()
            if (library.any { it.id == row.my_food_id }) return@withTransaction RequestedSave.REJECTED
            val updated = revised(marker.packagedSave() ?: return@withTransaction RequestedSave.REJECTED, food)
                ?: return@withTransaction RequestedSave.REJECTED
            if (updated.match(library).kind == PackagedMatchKind.AMBIGUOUS) return@withTransaction RequestedSave.AMBIGUOUS
            // "Don't save", Undo or a since-deleted food do not outlive a new request to save.
            if (marker.state != "ready") check(dao.transitionAction(marker.id, marker.state, "ready") == 1)
            check(dao.updateActionPayload(marker.id, "ready", Json.encodeToString(updated)) == 1)
            dao.updateEntries(listOf(approve(row)))
            when (dao.action(marker.id)?.state) {
                "created" -> RequestedSave.CREATED.also { finishRequest(actionId) }
                "matched" -> RequestedSave.MATCHED.also { finishRequest(actionId) }
                // PK-09: the saved food stays as it is until I review the comparison.
                else -> RequestedSave.DIFFERENT
            }
        }

    /** SK-19: the chat card that asked for the save reads "Saved to My Foods" once it is. */
    suspend fun finishRequest(actionId: String?) {
        val action = actionId?.let { dao.action(it) } ?: return
        if (action.state in setOf("ready", "offered")) dao.transitionAction(action.id, action.state, "confirmed")
    }

    private suspend fun openEntry(entryId: String): FoodEntry? {
        val row = dao.entry(entryId) ?: return null
        if (row.status != "proposed" && !row.isLogged()) return null
        if (row.status == "proposed" && row.proposal_message_id?.let { dao.message(it)?.proposal_resolution } != null)
            return null
        return row
    }

    /** PK-10/11: the capture with the editor's values, or null while it cannot be saved. */
    private fun revised(original: PackagedSave, food: MyFood): PackagedSave? {
        if (original.food.barcode != null && food.barcode != original.food.barcode) return null
        // A changed weight/volume reference also changes the implied label nutrition.
        val changed = if (food.equivalent_amount != original.food.equivalent_amount ||
            food.equivalent_unit != original.food.equivalent_unit) food.copy(source = MyFoodSource.MANUAL, sourceUrl = null)
            else food
        return original.withDetails(changed).let { capture ->
            if (changed.source == MyFoodSource.MANUAL) capture.copy(food = capture.food.copy(source = MyFoodSource.MANUAL, sourceUrl = null))
            else capture
        }.takeIf { it.complete }
    }

    /** LT-12a, SC-19: a web-found pack has no barcode until I scan or type the one on it. */
    suspend fun attachBarcode(entryId: String, code: String): Boolean = database.withTransaction {
        val row = dao.entry(entryId) ?: return@withTransaction false
        if (row.status != "proposed" && !row.isLogged()) return@withTransaction false
        val marker = dao.action(packagedSaveId(entryId)) ?: return@withTransaction false
        val original = marker.packagedSave()?.takeIf { marker.state == "ready" && it.labelReader == WEB_READER }
            ?: return@withTransaction false
        val used = foods.snapshot().any { it.food.barcode == code }
        val food = BarcodeNudges.attach(original.food, code, used) ?: return@withTransaction false
        dao.updateActionPayload(marker.id, "ready", Json.encodeToString(original.copy(food = food))) == 1
    }

    /** PK-11: called within the transaction that updates the proposed food. */
    suspend fun editReview(before: FoodEntry, after: FoodEntry, changedNutrients: Set<String>) {
        val marker = dao.action(packagedSaveId(before.id)) ?: return
        if (marker.state != "ready") return
        val original = marker.packagedSave() ?: return
        val changedIdentity = buildSet {
            if (before.name != after.name) add("name")
            if (before.brand != after.brand) add("brand")
            if (before.product_size != after.product_size) add("pack_size")
        }
        val updated = original.afterReview(after.name, after.brand, after.product_size, changedIdentity,
            after.quantity, after.unit, after.foodItem().allValues(), changedNutrients)
        if (updated != original) check(dao.updateActionPayload(marker.id, "ready", Json.encodeToString(updated)) == 1)
    }

    suspend fun approve(row: FoodEntry): FoodEntry {
        val marker = dao.action(packagedSaveId(row.id)) ?: return row
        if (marker.state != "ready") return row
        val capture = marker.packagedSave() ?: return row
        if (!capture.complete) return row
        val match = capture.match(foods.snapshot())
        val (id, state) = when (match.kind) {
            PackagedMatchKind.NEW -> {
                val id = RecordIds.new()
                foods.save(capture.food, id)
                id to "created"
            }
            PackagedMatchKind.MATCH -> {
                val existing = requireNotNull(match.existing)
                if (match.attachBarcode) foods.save(existing.food.copy(barcode = capture.food.barcode), existing.id)
                existing.id to "matched"
            }
            PackagedMatchKind.DIFFERENT -> requireNotNull(match.existing).id to "different"
            PackagedMatchKind.AMBIGUOUS -> {
                check(dao.transitionAction(marker.id, "ready", "ambiguous") == 1)
                return row
            }
        }
        check(dao.transitionAction(marker.id, "ready", state) == 1)
        // PK-17/18: persist the product-only outbox with the local save, never upload inside a Room transaction.
        if (state == "created" || state == "matched" && match.attachBarcode) {
            val preferences = try { settings?.first() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { null }
            val owner = preferences?.account?.id
            val code = capture.food.barcode
            val decision = catalogShareDecision(preferences?.shareCatalogProducts == true, owner, owner)
            // LT-09: a food filled from the catalog is never sent back to it.
            if (capture.labelReader != CATALOG_READER && decision != CatalogShareDecision.BLOCKED && owner != null && code != null && appVersion != null) {
                // LT-12a: a cited web result goes with its page; values I changed are manual and give no draft.
                val draft = if (capture.labelReader == WEB_READER) {
                    CatalogDraftSubmission.fromChatWeb(capture.food, capture.pageBarcode, appVersion)
                } else CatalogDraftSubmission.automaticLabel(capture.food, code,
                    if (capture.barcodeFromPhoto) LabelBarcodeMatch.MATCHED else LabelBarcodeMatch.NOT_SEEN,
                    appVersion, capture.labelReader, "chat")
                if (draft != null) dao.insertAction(ChatActionRow(packagedShareId(row.id), marker.message_id,
                    PACKAGED_SHARE, Json.encodeToString(PendingPackagedShare(owner, draft, System.currentTimeMillis())),
                    "ready"))
            }
        }
        return row.copy(my_food_id = id)
    }

    /** Undo only this library save; never alter logged nutrition, timestamps, or Health Connect. */
    suspend fun undo(entryId: String) = database.withTransaction {
        val marker = dao.action(packagedSaveId(entryId)) ?: return@withTransaction
        if (marker.state != "created") return@withTransaction
        val capture = marker.packagedSave() ?: return@withTransaction
        val entry = dao.entry(entryId)?.takeIf(FoodEntry::isLogged) ?: return@withTransaction
        val id = entry.my_food_id ?: return@withTransaction
        val saved = foods.snapshot().firstOrNull { it.id == id }
        if (saved?.food == capture.food && dao.otherFoodLinks(id, entryId) == 0) foods.delete(id)
        dao.updateEntries(listOf(entry.copy(my_food_id = null)))
        check(dao.transitionAction(marker.id, "created", "undone") == 1)
        listOf("consent", "ready", "queued").forEach { dao.transitionAction(packagedShareId(entryId), it, "not_shared") }
    }
}
