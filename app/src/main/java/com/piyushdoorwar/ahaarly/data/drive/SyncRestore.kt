package com.piyushdoorwar.ahaarly.data.drive

import com.piyushdoorwar.ahaarly.data.backup.BackupCodec
import com.piyushdoorwar.ahaarly.data.backup.BackupPreferences
import com.piyushdoorwar.ahaarly.data.backup.BackupProfile
import com.piyushdoorwar.ahaarly.data.backup.BackupSnapshot
import com.piyushdoorwar.ahaarly.data.db.*
import kotlinx.serialization.json.*
import java.io.File
import java.time.LocalDate

/** DS-14: verify a complete contiguous chain before changing any local data. */
internal fun rebuildSyncRows(snapshot: SyncSnapshot, segments: List<SyncSegment>, head: SyncHead): List<SyncRow> {
    head.validate(head.device)
    snapshot.validate(head.device)
    if (snapshot.number != head.snapshot || snapshot.through > head.through)
        throw InvalidSyncFile("Invalid backup snapshot.")
    val rows = snapshot.rows.associateByTo(linkedMapOf()) { it.table to it.id }
    var number = snapshot.number
    var through = snapshot.through
    segments.forEach { segment ->
        segment.validate(head.device)
        if (segment.number != number + 1 || segment.through <= through ||
            segment.changes.any { it.changedAt <= through })
            throw InvalidSyncFile("A backup segment is missing or invalid.")
        segment.changes.forEach { row ->
            val key = row.table to row.id
            if (row.row == null) rows.remove(key) else rows[key] = row
        }
        number = segment.number
        through = segment.through
    }
    if (number != head.segment || through != head.through)
        throw InvalidSyncFile("A backup segment is missing or invalid.")
    return rows.values.toList()
}

private fun hash(value: JsonElement): String =
    value.jsonPrimitive.content.also { SyncNames.photo(it) }

internal fun photoReferences(rows: List<SyncRow>): Set<String> = buildSet {
    rows.forEach { record ->
        val row = record.row ?: return@forEach
        if (record.table == "message") row["image_hashes"]?.jsonArray?.forEach { add(hash(it)) }
        if (record.table == "settings" && record.id == "profile")
            row["photo_hash"]?.takeUnless { it == JsonNull }?.let { add(hash(it)) }
    }
}

/** Decode only known row types, never restore a device-local database id or HC id. */
internal fun decodeSyncLibrary(rows: List<SyncRow>, photos: Map<String, File>): BackupSnapshot {
    val images = linkedMapOf<String, File>()
    fun image(hash: String, path: String) {
        val file = photos[hash] ?: throw InvalidSyncFile("A backup photo is missing.")
        images[path] = file
    }
    fun records(table: String) = rows.filter { it.table == table }
    fun row(record: SyncRow) = record.row ?: throw InvalidSyncFile("Invalid backup record.")
    fun identity(record: SyncRow, actual: String) {
        if (record.id != actual) throw InvalidSyncFile("Invalid backup record identity.")
    }
    val entries = records("food_entry").map {
        val food = syncJson.decodeFromJsonElement<FoodEntry>(row(it))
        identity(it, food.id)
        if (food.hc_record_id != null || food.synced_at != null || food.sync_error != null)
            throw InvalidSyncFile("Invalid device-specific data.")
        food
    }
    val drinks = records("drink_entry").map {
        val drink = syncJson.decodeFromJsonElement<DrinkEntry>(row(it))
        identity(it, drink.id)
        if (drink.mayBeSynced || drink.syncError != null) throw InvalidSyncFile("Invalid device-specific data.")
        drink
    }
    val conversations = records("conversation").map {
        syncJson.decodeFromJsonElement<Conversation>(row(it)).also { value -> identity(it, value.id) }
    }
    val messages = records("message").map {
        val data = row(it)
        val message = syncJson.decodeFromJsonElement<ChatMessage>(JsonObject(data - "image_hashes"))
        identity(it, message.id)
        val date = LocalDate.parse(message.date).toString()
        val paths = data["image_hashes"]?.jsonArray.orEmpty().map { ref ->
            val hash = hash(ref)
            val path = "$date/$hash.jpg"
            image(hash, path)
            path
        }
        message.copy(image_paths = paths.takeIf { list -> list.isNotEmpty() }?.let { list -> Json.encodeToString(list) })
    }
    val foods = records("my_food").map {
        syncJson.decodeFromJsonElement<StoredFood>(row(it)).also { value -> identity(it, value.id) }
    }
    val actions = records("chat_action").map {
        syncJson.decodeFromJsonElement<ChatActionRow>(row(it)).also { value -> identity(it, value.id) }
    }
    val usage = records("usage_log").mapIndexed { index, record ->
        syncJson.decodeFromJsonElement<UsageRow>(row(record)).also { identity(record, it.uid) }.copy(id = index + 1L)
    }
    val settings = records("settings").associate { it.id to row(it) }
    val profile = settings["profile"]?.let { value ->
        value["photo_hash"]?.takeUnless { it == JsonNull }?.let { image(hash(it), BackupCodec.PROFILE_IMAGE) }
        syncJson.decodeFromJsonElement<BackupProfile>(value.getValue("profile"))
    } ?: BackupProfile()
    val prefs = settings["preferences"]?.let { syncJson.decodeFromJsonElement<BackupPreferences>(it) } ?: BackupPreferences()
    // DC-03b: a restore point can mix rows from before and after days became calendar days; the rule fits both.
    return BackupSnapshot(entries, conversations, messages, foods, actions, usage, profile, prefs, images, drinks).onCalendarDays()
}
