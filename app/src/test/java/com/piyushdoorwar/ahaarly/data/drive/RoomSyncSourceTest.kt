package com.piyushdoorwar.ahaarly.data.drive

import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RoomSyncSourceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun DS_04_food_sync_metadata_is_removed_even_from_edit_snapshots() {
        val original = FoodEntry(id = "old", date = "2026-01-01", eaten_at = 100, eaten_at_offset = 0,
            meal_type = "lunch", name = "Fixture", brand = null, quantity = 1.0, unit = "cup",
            kcal = 100.0, protein_g = 5.0, carbs_g = 15.0, fat_g = 2.0, fiber_g = null,
            nutrients = "{}", confidence = "high", note = null, proposal_message_id = null,
            status = "synced", hc_record_id = "private-device-id", hc_version = 5, synced_at = 200,
            sync_error = "device error", created_at = 100, updated_at = 200)
        val wire = foodSyncRow(original.copy(id = "edit", edit_snapshot = Json.encodeToString(original)))
        val nested = Json.parseToJsonElement(wire.getValue("edit_snapshot").jsonPrimitive.content).jsonObject
        for (row in listOf(wire, nested)) {
            assertTrue(setOf("hc_record_id", "hc_version", "synced_at", "sync_error").none { it in row })
            assertEquals("confirmed", row.getValue("status").jsonPrimitive.content)
        }
        assertEquals("old", nested.getValue("id").jsonPrimitive.content)
    }

    @Test fun DS_04_drink_sync_metadata_is_removed_without_losing_volume() {
        val wire = drinkSyncRow(DrinkEntry("drink", "2026-01-01", 100, 0, "Water", true, 250.0,
            status = "synced", syncVersion = 3, mayBeSynced = true, syncError = "device error"))
        assertTrue(setOf("syncVersion", "mayBeSynced", "syncError").none { it in wire })
        assertEquals("local", wire.getValue("status").jsonPrimitive.content)
        assertEquals("250.0", wire.getValue("volumeMl").jsonPrimitive.content)
    }

    @Test fun DS_02_usage_wire_identity_is_not_the_local_integer_key() {
        val row = UsageRow(id = 12, created_at = 1, purpose = "chat", date = null, model = "fixture",
            input_tokens = 2, output_tokens = 3, cache_creation_tokens = 0, cache_read_tokens = 0,
            stop_reason = null, request_id = "req_ant_01", credits_micro = 110_000L)
        val wire = usageSyncRow(row)
        assertFalse("id" in wire)
        assertFalse("credits_micro" in wire)
        assertEquals(row.uid, wire.getValue("uid").jsonPrimitive.content)
        assertEquals(wire, usageSyncRow(row.copy(id = 17, credits_micro = 999_000L)))
    }

    @Test fun DS_09_identical_photo_bytes_have_one_name_regardless_of_local_path() {
        val a = File(temp.newFolder(), "a.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val b = File(temp.newFolder(), "b.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertEquals(SyncNames.photo(a.sha256()), SyncNames.photo(b.sha256()))
        b.appendBytes(byteArrayOf(4))
        assertNotEquals(SyncNames.photo(a.sha256()), SyncNames.photo(b.sha256()))
    }
}
