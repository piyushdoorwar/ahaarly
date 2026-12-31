package com.piyushdoorwar.ahaarly.data.drive

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.Conversation
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.data.db.StoredFood
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.backup.BackupProfile
import com.piyushdoorwar.ahaarly.data.backup.BackupPreferences
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import org.junit.Assert.*
import org.junit.Test

class SyncRestoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val device = "d165bcef-9f14-4b86-93e4-14194aa8c95c"

    private inline fun <reified T> wire(value: T): JsonObject = syncJson.encodeToJsonElement(value).jsonObject

    @Test fun DS_24_restore_latest_round_trip_with_real_row_types_and_photo() {
        val photo = File(temporary.newFolder(), "fixture.jpg").apply { writeBytes(byteArrayOf(1,2,3)) }
        val hash = photo.sha256()
        val conversation = Conversation("chat", null, 1, 2, "Lunch")
        val message = ChatMessage("m", "2026-12-11", "user", "Fixture", api_content = "[]", created_at = 1, chat_id = "chat")
        val messageWire = JsonObject((wire(message) - "image_paths") + ("image_hashes" to JsonArray(listOf(JsonPrimitive(hash)))))
        val drink = DrinkEntry("d", "2026-12-11", 1, 0, "Water", true, 250.0)
        val usage = UsageRow(id=99, created_at=1, purpose="chat", date=null, model="fixture",
            input_tokens=2, output_tokens=3, cache_creation_tokens=0, cache_read_tokens=0, stop_reason=null, request_id=null)
        val saved = StoredFood("food", """{"name":"Fixture"}""", 1)
        val action = ChatActionRow("action", "m", "fixture", "{}")
        val profile = BackupProfile("Fixture")
        val prefs = BackupPreferences(photoDays = 7)
        val base = SyncSnapshot(device, 0, 10, listOf(
            SyncRow("conversation", conversation.id, 10, wire(conversation)),
            SyncRow("message", message.id, 10, messageWire),
            SyncRow("drink_entry", drink.id, 10, drinkSyncRow(drink)),
            SyncRow("usage_log", usage.uid, 10, usageSyncRow(usage)),
            SyncRow("my_food", saved.id, 10, wire(saved)),
            SyncRow("chat_action", action.id, 10, wire(action)),
            SyncRow("settings","profile",10, buildJsonObject { put("profile", wire(profile)); put("photo_hash", hash) }),
            SyncRow("settings","preferences",10,wire(prefs)),
        ))
        val changes = SyncSegment(device, 1, 11, listOf(SyncRow("drink_entry", drink.id, 11)))
        val head = SyncHead(device, 1, 0, 11, "Phone", "test", "2026-12-11T00:00:00Z")
        val latest = decodeSyncLibrary(rebuildSyncRows(base,listOf(changes),head),mapOf(hash to photo))
        assertEquals(listOf(conversation), latest.conversations)
        assertEquals(message.copy(image_paths = "[\"2026-12-11/$hash.jpg\"]"), latest.messages.single())
        assertEquals(listOf(saved), latest.foods)
        assertEquals(listOf(action), latest.actions)
        assertEquals(usage.copy(id=1), latest.usage.single())
        assertEquals(profile, latest.profile)
        assertEquals(prefs, latest.settings)
        assertTrue(latest.drinks.isEmpty())
        assertEquals(setOf("2026-12-11/$hash.jpg","profile/photo.jpg"),latest.images.keys)
        assertEquals(listOf(drink), decodeSyncLibrary(base.rows,mapOf(hash to photo)).drinks)
    }
    @Test fun DC_03b_a_restore_point_with_old_and_new_rows_files_each_on_its_own_date() {
        val at = java.time.OffsetDateTime.parse("2026-12-08T01:00:00+05:30").toInstant().toEpochMilli()
        val old = DrinkEntry("old", "2026-12-07", at, 19_800, "Water", true, 250.0)
        val new = old.copy(id = "new", date = "2026-12-08")
        val moved = old.copy(id = "moved")
        val base = SyncSnapshot(device, 0, 10, listOf(old, moved).map { SyncRow("drink_entry", it.id, 10, drinkSyncRow(it)) })
        val changes = SyncSegment(device, 1, 11, listOf(new, moved.copy(date = "2026-12-08")).map { SyncRow("drink_entry", it.id, 11, drinkSyncRow(it)) })
        val head = SyncHead(device, 1, 0, 11, "Phone", "test", "2026-12-11T00:00:00Z")
        val restored = decodeSyncLibrary(rebuildSyncRows(base, listOf(changes), head), emptyMap()).drinks
        assertEquals(mapOf("old" to "2026-12-08", "new" to "2026-12-08", "moved" to "2026-12-08"), restored.associate { it.id to it.date })
        assertEquals(setOf(at), restored.map { it.consumedAt }.toSet())
    }
    private fun record(id: String, time: Long) = SyncRow("message", id, time, buildJsonObject { put("id", id) })
    @Test fun DS_14_rebuild_preserves_updates_inserts_and_deletes() {
        val base = SyncSnapshot(device, 0, 10, listOf(record("a", 10), record("b", 10)))
        val changes = listOf(SyncSegment(device, 1, 11, listOf(SyncRow("message", "a", 11))),
            SyncSegment(device, 2, 12, listOf(record("b", 12), record("c", 12))))
        val head = SyncHead(device, 2, 0, 12, "Phone", "test", "2026-12-11T00:00:00Z")
        assertEquals(listOf(record("b", 12), record("c", 12)), rebuildSyncRows(base, changes, head))
        assertEquals(setOf("a", "b"), base.rows.map { it.id }.toSet())
        try { rebuildSyncRows(base, changes.drop(1), head); fail("Missing segment accepted") }
        catch (_: InvalidSyncFile) { }
    }
    @Test fun DS_17_legacy_backups_are_retained_until_thirty_days() {
        val first = java.time.Instant.parse("2026-11-11T00:00:00Z")
        assertFalse(legacyCleanupDue(first, first.plusSeconds(30*86400L-1)))
        assertTrue(legacyCleanupDue(first, first.plusSeconds(30*86400L)))
        assertFalse(legacyCleanupDue(null, first))
    }

    @Test fun DS_11_retention_only_photo_change_creates_delta() {
        val a = "a".repeat(64)
        val before = SyncRow("message", "m", 1, buildJsonObject { putJsonArray("image_hashes") { add(a) } })
        val after = SyncRow("message", "m", 2, buildJsonObject { putJsonArray("image_hashes") {} })
        assertEquals(listOf(after.copy(changedAt = 3)), snapshotDelta(listOf(before), listOf(after),3))
        assertTrue(snapshotDelta(listOf(before), listOf(before.copy(changedAt=2)),3).isEmpty())
        assertEquals(listOf(SyncRow("message","m",3)),snapshotDelta(listOf(before),emptyList(),3))
    }

    @Test fun DS_13_photo_references_include_profile_and_messages_but_not_tombstones() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val rows = listOf(SyncRow("message", "m", 1, buildJsonObject { putJsonArray("image_hashes") { add(a) } }),
            SyncRow("settings", "profile", 2, buildJsonObject { put("photo_hash", b) }),
            SyncRow("message", "deleted", 3))
        assertEquals(setOf(a, b), photoReferences(rows))
    }
}
