package com.piyushdoorwar.ahaarly.data.drive

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.data.backup.BackupCodec
import com.piyushdoorwar.ahaarly.data.backup.SyncProfile
import com.piyushdoorwar.ahaarly.data.backup.SyncSettingsTracker
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.SyncSetting
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files

/** DS-04: normalize sync-only states and strip nested Health Connect metadata as well. */
internal fun foodSyncRow(food: FoodEntry): JsonObject {
    val clean = food.copy(
        status = if (food.status in setOf("confirmed", "synced", "sync_failed")) "confirmed" else food.status,
        hc_record_id = null, hc_version = 1, synced_at = null, sync_error = null,
        edit_snapshot = null,
    )
    val data = syncJson.encodeToJsonElement(clean).jsonObject.toMutableMap()
    listOf("hc_record_id", "hc_version", "synced_at", "sync_error").forEach(data::remove)
    // The edit snapshot is a serialized FoodEntry, not an opaque string to upload unchecked.
    food.edit_snapshot?.let {
        val original = Json.decodeFromString<FoodEntry>(it)
        data["edit_snapshot"] = JsonPrimitive(foodSyncRow(original).toString())
    }
    return JsonObject(data)
}

internal fun drinkSyncRow(drink: DrinkEntry): JsonObject {
    val clean = drink.copy(
        status = if (drink.status in setOf("pending", "synced", "local")) "local" else drink.status,
        syncVersion = 1, mayBeSynced = false, syncError = null,
    )
    return JsonObject(syncJson.encodeToJsonElement(clean).jsonObject -
        setOf("syncVersion", "mayBeSynced", "syncError"))
}

internal fun usageSyncRow(usage: UsageRow): JsonObject =
    JsonObject(syncJson.encodeToJsonElement(usage).jsonObject - "id")

private inline fun <reified T> wire(value: T): JsonObject = syncJson.encodeToJsonElement(value).jsonObject

/**
 * Capture row contents and their outbox watermark in one Room transaction.
 * Hold the retention lock only through local staging, never through network I/O.
 */
internal class RoomSyncSource(
    private val database: AhaarlyDatabase, private val settings: SyncSettingsTracker,
    private val photos: PhotoStore, private val cache: File,
) : SyncSource {
    private val outbox = database.syncOutbox()
    private val backup = database.backupDao()
    private val day = database.dayDao()
    private val drinks = database.drinkDao()

    override suspend fun capture(full: Boolean): SyncCapture = withContext(Dispatchers.IO) {
        settings.reconcile()
        val stage = Files.createTempDirectory(cache.toPath(), "drive-sync-").toFile()
        try {
            photos.keepRetainedPhotos {
                val files = linkedMapOf<String, File>()
                val hashes = mutableMapOf<String, String>()
                fun retain(file: File): String? {
                    if (!file.isFile) return null
                    return hashes.getOrPut(file.absolutePath) {
                        val hash = file.sha256()
                        if (hash !in files) {
                            val target = File(stage, SyncNames.photo(hash))
                            file.copyTo(target)
                            check(target.sha256() == hash)
                            files[hash] = target
                        }
                        hash
                    }
                }
                fun message(row: ChatMessage): JsonObject {
                    val refs = row.imagePaths().filter(BackupCodec::imagePathValid)
                        .filter { it != BackupCodec.PROFILE_IMAGE }
                        .mapNotNull { retain(photos.file(it)) }
                    return JsonObject((wire(row) - "image_paths") + ("image_hashes" to JsonArray(refs.map(::JsonPrimitive))))
                }
                fun setting(row: SyncSetting): JsonObject = when (row.id) {
                    "profile" -> {
                        val profile = Json.decodeFromString<SyncProfile>(row.data)
                        val hash = profile.photo?.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{1,120}[.]jpg")) }
                            ?.let { retain(photos.profilePhoto(it)) }
                        JsonObject(mapOf("profile" to wire(profile.profile),
                            "photo_hash" to (hash?.let(::JsonPrimitive) ?: JsonNull)))
                    }
                    "preferences" -> Json.parseToJsonElement(row.data).jsonObject
                    else -> throw InvalidSyncFile("Invalid settings record.")
                }
                val (through, rows) = database.withTransaction {
                    // Reserve a logical time for a retention-only daily change, before concurrent writers.
                    if (full) outbox.reserveTime()
                    val through = outbox.lastChangeTime()
                    val changes = outbox.pending()
                    val times = changes.associate { (it.table_name to it.row_id) to it.changed_at }
                    fun record(table: String, id: String, value: JsonObject) =
                        SyncRow(table, id, times[table to id] ?: through, value)
                    val rows = if (full) buildList {
                        backup.entries().forEach { add(record("food_entry", it.id, foodSyncRow(it))) }
                        drinks.all().forEach { add(record("drink_entry", it.id, drinkSyncRow(it))) }
                        backup.conversations().forEach { add(record("conversation", it.id, wire(it))) }
                        backup.messages().forEach { add(record("message", it.id, message(it))) }
                        backup.actions().forEach { add(record("chat_action", it.id, wire(it))) }
                        day.foods().forEach { add(record("my_food", it.id, wire(it))) }
                        backup.usage().forEach { add(record("usage_log", it.uid, usageSyncRow(it))) }
                        outbox.settings().forEach { add(record("settings", it.id, setting(it))) }
                    } else changes.map { change ->
                        val id = change.row_id
                        val data = if (change.operation == "delete") null else when (change.table_name) {
                            "food_entry" -> day.entry(id)?.let(::foodSyncRow)
                            "drink_entry" -> drinks.entry(id)?.let(::drinkSyncRow)
                            "conversation" -> day.conversation(id)?.let { wire(it) }
                            "message" -> day.message(id)?.let(::message)
                            "chat_action" -> day.action(id)?.let { wire(it) }
                            "my_food" -> outbox.food(id)?.let { wire(it) }
                            "usage_log" -> outbox.usage(id)?.let(::usageSyncRow)
                            "settings" -> outbox.setting(id)?.let(::setting)
                            else -> throw InvalidSyncFile("Unknown backup table.")
                        } ?: if (change.operation == "delete") null else throw InvalidSyncFile("A changed row is missing.")
                        SyncRow(change.table_name, id, change.changed_at, data)
                    }
                    through to rows
                }
                SyncCapture(through, rows, files, stage)
            }
        } catch (error: Throwable) {
            stage.deleteRecursively()
            throw error
        }
    }

    override suspend fun acknowledge(through: Long) {
        database.withTransaction {
            outbox.observeAppliedTime(through)
            outbox.acknowledgeThrough(through)
        }
    }
}
