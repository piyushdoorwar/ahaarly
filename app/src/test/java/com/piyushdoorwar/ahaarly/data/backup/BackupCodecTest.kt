package com.piyushdoorwar.ahaarly.data.backup

import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardPreferences
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.Conversation
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.StoredFood
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource

class BackupCodecTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `BK-23 counts logged entries the backup would remove from the local log`() {
        val meal = FoodEntry("older", "2026-12-06", 1, 0, "lunch", "Invented wrap", null,
            1.0, "piece", 190.0, 10.0, 25.0, 6.0, null, "{}", "high", null,
            proposal_message_id = null, status = "synced", created_at = 1, updated_at = 1)
        val drink = DrinkEntry("drink", meal.date, 1, 0, "Water", true, 250.0)
        val backup = snapshot().copy(
            entries = listOf(meal, meal.copy(id = "draft", status = "proposed")),
            drinks = listOf(drink, drink.copy(id = "deleted", status = "pending_delete")),
        )
        assertEquals(0, backup.missingLogEntries(listOf(meal.id), listOf(drink.id)))
        assertEquals(4, backup.missingLogEntries(
            listOf(meal.id, "newer", "draft"), listOf(drink.id, "new-drink", "deleted"),
        ))
    }

    @Test fun `DC-03b a backup from the old rule files late-night rows on their own date and a new one is left alone`() {
        val at = java.time.OffsetDateTime.parse("2026-12-08T01:00:00+05:30")
        val meal = FoodEntry("late", "2026-12-07", at.toInstant().toEpochMilli(), at.offset.totalSeconds, "dinner", "Invented wrap", null,
            1.0, "piece", 190.0, 10.0, 25.0, 6.0, null, "{}", "high", null,
            proposal_message_id = null, status = "synced", hc_version = 2, created_at = 1, updated_at = 1)
        val drink = DrinkEntry("late-drink", "2026-12-07", meal.eaten_at, meal.eaten_at_offset, "Water", true, 250.0, "late")
        val day = meal.copy(id = "day", date = "2026-12-08", eaten_at = meal.eaten_at + 3 * 3_600_000L)
        val rows = snapshot().copy(entries = listOf(meal, day), drinks = listOf(drink))
        val current = encode(rows).toString(Charsets.UTF_8)
        val marker = "\"food_day\":\"calendar\","
        assertTrue(marker in current)
        fun read(text: String) = BackupCodec.read(text.byteInputStream(), temporary.newFolder())

        val old = read(current.replace(marker, ""))
        assertEquals(listOf(meal.copy(date = "2026-12-08"), day), old.entries)
        assertEquals(listOf(drink.copy(date = "2026-12-08")), old.drinks)
        assertEquals("written again as a new backup it stays the same", old, read(encode(old).toString(Charsets.UTF_8)))
        assertEquals("a marked backup is taken as it is", rows.entries, read(current).entries)
    }

    @Test fun `BK-02 round trips saved data and streams photos`() {
        val photo = temporary.newFile("avatar.jpg").apply { writeBytes(ByteArray(32_000) { it.toByte() }) }
        val chatPhoto = temporary.newFile("chat.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val original = snapshot().copy(images = mapOf(
            "2026-12-07/food.jpg" to chatPhoto,
            BackupCodec.PROFILE_IMAGE to photo,
        ))
        val bytes = encode(original)
        val restored = BackupCodec.read(bytes.inputStream(), temporary.newFolder())

        assertEquals(original.copy(images = emptyMap()), restored.copy(images = emptyMap()))
        assertEquals(original.images.keys, restored.images.keys)
        original.images.forEach { (path, file) ->
            assertArrayEquals(file.readBytes(), restored.images.getValue(path).readBytes())
        }
    }

    @Test fun `SEC-17 too many rows, a huge row and too many photos are refused with one plain reason`() {
        val chat = snapshot().conversations.single()
        val huge = snapshot().copy(conversations = listOf(chat.copy(title = "x".repeat(BackupCodec.MAX_ROW_BYTES))))
        val rows = List(BackupCodec.MAX_ROWS + 1) { chat }
        val photo = temporary.newFile("tiny.jpg").apply { writeBytes(byteArrayOf(1)) }
        val photos = (0..BackupCodec.MAX_PHOTOS).associate { "2026-12-07/invented-$it.jpg" to photo }
        listOf(huge, snapshot().copy(conversations = rows), snapshot().copy(images = photos)).forEach { backup ->
            val problem = assertThrows(InvalidBackup::class.java) {
                BackupCodec.read(encode(backup).inputStream(), temporary.newFolder())
            }
            assertEquals("This file is too large to be an Ahaarly backup.", problem.message)
        }
    }

    @Test fun `SC-16 backups retain captured source and URL`() {
        val saved = MyFood(name = "Test pack", source = MyFoodSource.WEB_SEARCH,
            sourceUrl = "https://brand.example/product", portion = 100.0, unit = "g")
        val backup = snapshot().copy(foods = listOf(StoredFood("cited", Json.encodeToString(saved), 1)))
        val restored = BackupCodec.read(encode(backup).inputStream(), temporary.newFolder())
        val restoredFood = Json.decodeFromString<MyFood>(restored.foods.single().data)
        assertEquals(saved, restoredFood)
    }

    @Test fun `BK-03 writes only backed up settings and profile fields`() {
        val withCredits = snapshot().let { snap ->
            snap.copy(usage = snap.usage.map { it.copy(credits_micro = 250_000L) })
        }
        val json = encode(withCredits).decodeToString()
        listOf("api_key", "tink_keyset", "shared_health_kinds", "older_health_history", "health_records",
            "dashboard_sources", "hydration_sync", "signed_in_account", "verified_local_owner", "session_ciphertext",
            "drive_backup", "credits_micro").forEach {
            assertFalse("Unexpected field $it in backup", json.contains("\"$it\""))
        }
        val restored = BackupCodec.read(json.byteInputStream(), temporary.newFolder())
        assertTrue(restored.usage.all { it.credits_micro == null })
    }

    @Test fun `BK-22 unsupported photo retention falls back to 30 days`() {
        for (days in listOf(-1, 1, 365)) {
            val original = snapshot().let { it.copy(settings = it.settings.copy(photoDays = days)) }
            val restored = BackupCodec.read(encode(original).inputStream(), temporary.newFolder())
            assertEquals(30, restored.settings.photoDays)
            assertEquals(original.entries, restored.entries)
            assertEquals(original.profile, restored.profile)
        }
    }

    @Test fun `BK-22 supported photo retention survives restore`() {
        for (days in listOf(0, 7, 30, 90)) {
            val original = snapshot().let { it.copy(settings = it.settings.copy(photoDays = days)) }
            val restored = BackupCodec.read(encode(original).inputStream(), temporary.newFolder())
            assertEquals(days, restored.settings.photoDays)
        }
    }

    @Test fun `BK-07 rejects unsupported versions with a clear reason`() {
        val json = encode(snapshot()).decodeToString().replace("\"version\":${BackupMigrations.CURRENT}", "\"version\":${BackupMigrations.CURRENT + 1}")
        val error = assertThrows(InvalidBackup::class.java) {
            BackupCodec.read(json.byteInputStream(), temporary.newFolder())
        }
        assertEquals("This backup needs a newer version of Ahaarly.", error.message)
    }

    @Test fun `SK-58 backup preserves the edit snapshot and resolved card`() {
        val sample = snapshot()
        val original = FoodEntry("original", "2026-12-07", 1, 0, "lunch", "Invented wrap", null,
            1.0, "piece", 190.0, 10.0, 25.0, 6.0, null, "{}", "high", null,
            proposal_message_id = "message", status = "synced", created_at = 1, updated_at = 1)
        val edit = original.copy(id = "pending-edit", status = "proposed", quantity = 2.0,
            edit_snapshot = Json.encodeToString(original))
        val backup = sample.copy(entries = listOf(original, edit), messages = sample.messages.map {
            it.copy(role = "assistant", proposal_resolution = "superseded")
        })
        assertEquals(backup, BackupCodec.read(encode(backup).inputStream(), temporary.newFolder()))
    }

    @Test fun `DH-15 restores old backups with no drink records or target history`() {
        val source = """{"format":"ahaarly-backup","version":1,"food_entries":[],"messages":[],"my_foods":[],
            "usage_log":[],"profile":{"name":"Asha","about_me":{"proteinTarget":60}}}"""
        val restored = BackupCodec.read(source.byteInputStream(), temporary.newFolder())
        assertEquals(60, restored.profile.about_me.proteinTarget)
        assertEquals(emptyList<DrinkEntry>(), restored.drinks)
        assertEquals(null, restored.settings.dashboard)
    }

    @Test fun `DH-15 backs up local drinks including retry state and dated targets`() {
        val original = snapshot().let { sample ->
            sample.copy(
                drinks = listOf(DrinkEntry("drink", "2026-12-07", 1000L, 0, "Water", true, 500.0,
                    status = "pending", syncVersion = 3L, mayBeSynced = true)),
                settings = sample.settings.copy(
                    dashboard = DashboardPreferences(mapOf("2026-12-07" to DailyTargets(fluids = 2000)), bottleMl = 500.0),
                ),
            )
        }
        assertEquals(original, BackupCodec.read(encode(original).inputStream(), temporary.newFolder()))
    }

    @Test fun `BK-05 rejects invalid photo paths before staging a file`() {
        val json = encode(snapshot()).decodeToString().replace("\"images\":{}", "\"images\":{\"../photo.jpg\":\"AQID\"}")
        val staging = temporary.newFolder()
        assertThrows(InvalidBackup::class.java) { BackupCodec.read(json.byteInputStream(), staging) }
        assertEquals(emptyList<String>(), staging.list().orEmpty().toList())
    }

    @Test fun `BK-12 backup content digest ignores export time and version and detects changes`() {
        fun digest(snapshot: BackupSnapshot, at: String, version: String): ByteArray {
            val hash = MessageDigest.getInstance("SHA-256")
            BackupCodec.write(ByteArrayOutputStream(), snapshot, at, version, hash)
            return hash.digest()
        }
        val data = snapshot()
        val hash = digest(data, "2026-12-07T12:00:00+05:30", "0.2.4")
        assertArrayEquals(hash, digest(data, "2026-12-08T12:00:00+05:30", "0.2.5"))
        assertFalse(hash.contentEquals(digest(data.copy(profile = BackupProfile(name = "Asha")), "", "")))
    }

    private fun encode(data: BackupSnapshot) = ByteArrayOutputStream().also {
        BackupCodec.write(it, data, "2026-12-07T10:00:00+05:30", "0.0.0-dev")
    }.toByteArray()

    private fun snapshot() = BackupSnapshot(
        entries = emptyList(),
        conversations = listOf(Conversation("chat", null, 1, 2, "Lunch")),
        messages = listOf(ChatMessage("message", "2026-12-07", "user", "Vegetable wrap",
            image_paths = "[\"2026-12-07/food.jpg\"]", api_content = "[]", created_at = 1, chat_id = "chat")),
        foods = listOf(StoredFood("food", """{"name":"Vegetable wrap"}""", 3)),
        actions = emptyList(),
        usage = emptyList(),
        profile = BackupProfile("Asha", AboutMe(proteinTarget = 60)),
        settings = BackupPreferences(model = "chat-model", summaryModel = "summary-model", photoDays = 90),
        images = emptyMap(),
    )

    @Test fun `BK-20 BK-21 a saved food missing a required value is kept and marked for review`() {
        val old = StoredFood("old", """{"name":"Invented chikki","portion":1,"unit":"piece",
            "nutrients":{"kcal":120,"carbs_g":15,"fat_g":6}}""", 3)
        val restored = BackupCodec.read(encode(snapshot().copy(foods = listOf(old))).inputStream(), temporary.newFolder())
        val food = Json.decodeFromString<MyFood>(restored.foods.single().data)
        assertEquals("Invented chikki", food.name)
        assertEquals(listOf("Protein"), food.issues())
    }
}
