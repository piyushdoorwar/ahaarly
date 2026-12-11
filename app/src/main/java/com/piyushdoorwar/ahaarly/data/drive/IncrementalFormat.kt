package com.piyushdoorwar.ahaarly.data.drive

import kotlinx.serialization.Serializable
import kotlinx.serialization.Required
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal const val SYNC_FORMAT = "ahaarly-drive-sync"
internal const val SYNC_VERSION = 1
internal val SYNC_TABLES = setOf("food_entry", "drink_entry", "conversation", "message",
    "chat_action", "my_food", "usage_log", "settings")

internal class InvalidSyncFile(message: String) : IllegalArgumentException(message)

@Serializable
internal data class SyncRow(
    val table: String, val id: String, val changedAt: Long, val row: JsonObject? = null,
    val operation: String = if (row == null) "delete" else "upsert",
) {
    fun validate() {
        if (table !in SYNC_TABLES || id.isBlank() || changedAt < 0 ||
            operation != (if (row == null) "delete" else "upsert")) throw InvalidSyncFile("Invalid backup record.")
    }
}

@Serializable
internal data class SyncHead(
    val device: String, val segment: Long, val snapshot: Long, val through: Long,
    val label: String, val appVersion: String, val writtenAt: String,
    @Required val format: String = SYNC_FORMAT, @Required val version: Int = SYNC_VERSION,
    // A file becomes a restore point only when explicitly published by the head.
    val restorePoints: List<Long> = listOf(snapshot),
) {
    fun validate(expected: String) {
        validateEnvelope(format, version, device, expected)
        if (snapshot < 0 || segment < snapshot || segment == Long.MAX_VALUE || through < 0 ||
            restorePoints.size !in 1..5 || restorePoints.firstOrNull() != snapshot ||
            restorePoints.any { it !in 0..snapshot } || restorePoints != restorePoints.distinct().sortedDescending() ||
            runCatching { java.time.Instant.parse(writtenAt) }.isFailure) throw InvalidSyncFile("Invalid backup head.")
    }
}

@Serializable
internal data class SyncSegment(
    val device: String, val number: Long, val through: Long, val changes: List<SyncRow>,
    @Required val format: String = SYNC_FORMAT, @Required val version: Int = SYNC_VERSION,
) {
    fun validate(expected: String) {
        validateEnvelope(format, version, device, expected)
        if (number <= 0 || through < 0 || changes.isEmpty()) throw InvalidSyncFile("Invalid backup segment.")
        validateRows(changes, through)
    }
}

@Serializable
internal data class SyncSnapshot(
    val device: String, val number: Long, val through: Long, val rows: List<SyncRow>,
    @Required val format: String = SYNC_FORMAT, @Required val version: Int = SYNC_VERSION,
) {
    fun validate(expected: String) {
        validateEnvelope(format, version, device, expected)
        if (number < 0 || through < 0 || rows.any { it.row == null }) throw InvalidSyncFile("Invalid backup snapshot.")
        validateRows(rows, through)
    }
}

private fun validateRows(rows: List<SyncRow>, through: Long) {
    rows.forEach(SyncRow::validate)
    if (rows.any { it.changedAt > through } || rows.distinctBy { it.table to it.id }.size != rows.size)
        throw InvalidSyncFile("Invalid backup records.")
}

private fun validateEnvelope(format: String, version: Int, device: String, expected: String) {
    if (version > SYNC_VERSION) throw InvalidSyncFile("This backup needs a newer version of Ahaarly.")
    if (version != SYNC_VERSION || format != SYNC_FORMAT || device != expected ||
        runCatching { UUID.fromString(device).toString() }.getOrNull() != device)
        throw InvalidSyncFile("Invalid backup file.")
}

internal object SyncNames {
    fun head(device: String) = "head-$device.json"
    fun segment(device: String, n: Long) = "seg-$device-$n.json"
    fun snapshot(device: String, n: Long) = "snap-$device-$n.json"
    fun photo(hash: String): String {
        require(hash.matches(Regex("[0-9a-f]{64}")))
        return "img-$hash.jpg"
    }
}

internal val syncJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }

internal fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
