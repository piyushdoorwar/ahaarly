package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.piyushdoorwar.ahaarly.core.time.LateNightDate
import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** DC-03b: the upgrade files late-night entries on their own date. Every food here is invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class LateNightRefileTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val file = app.getDatabasePath(DatabaseGate.NAME)
    private fun gate(step: Migration = calendarDayMigration()) = DatabaseGate(app) { addMigrations(step) }

    @Before fun clean() { file.parentFile?.listFiles().orEmpty().forEach { it.delete() } }

    private fun food(id: String, date: String, at: String, status: String = "synced", snapshot: String? = null): FoodEntry {
        val time = OffsetDateTime.parse(at)
        return FoodEntry(id, date, time.toInstant().toEpochMilli(), time.offset.totalSeconds, "dinner", "Invented soup $id", null,
            1.0, "bowl", 120.0, 4.0, 18.0, 3.0, 2.0, "{}", "high", null, "manual", "turn", status = status,
            hc_record_id = "record-$id", hc_version = 3, synced_at = 7, created_at = 5, updated_at = 6, edit_snapshot = snapshot)
    }
    private fun drink(id: String, date: String, at: String, foodId: String? = null): DrinkEntry {
        val time = OffsetDateTime.parse(at)
        return DrinkEntry(id, date, time.toInstant().toEpochMilli(), time.offset.totalSeconds, "Water", true, 250.0, foodId, "turn",
            DRINK_SYNCED, 2, true)
    }

    /** The tables did not change, so the old database is today's with the old version number. */
    private suspend fun oldDatabase(foods: List<FoodEntry>, drinks: List<DrinkEntry> = emptyList()) {
        val fresh = gate()
        assertTrue(fresh.open())
        fresh.database.dayDao().insertConversation(Conversation("day:2026-12-07", "2026-12-07", 1, 1, "Invented night"))
        fresh.database.dayDao().insert(ChatMessage("turn", "2026-12-07", "assistant", "Logged", api_content = "[]", created_at = 1, chat_id = "day:2026-12-07"))
        fresh.database.dayDao().insertEntries(foods)
        fresh.database.drinkDao().restore(drinks)
        fresh.database.close()
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.version = 13 }
    }

    private suspend fun <T> upgraded(read: suspend (AhaarlyDatabase) -> T): T {
        val gate = gate()
        assertTrue(gate.open())
        return read(gate.database).also { gate.database.close() }
    }

    private val foods = listOf(
        food("midnight", "2026-12-07", "2026-12-08T00:00:00+05:30"),
        food("late", "2026-12-07", "2026-12-08T03:59:00+05:30", status = "sync_failed"),
        food("four", "2026-12-08", "2026-12-08T04:00:00+05:30"),
        food("evening", "2026-12-07", "2026-12-07T23:59:00+05:30"),
        food("abroad", "2026-12-07", "2026-12-08T01:00:00-05:00"),
    )
    private val drinks = listOf(
        drink("linked", "2026-12-07", "2026-12-08T00:00:00+05:30", foodId = "midnight"),
        drink("alone", "2026-12-07", "2026-12-08T02:15:00+05:30"),
        drink("noon", "2026-12-07", "2026-12-07T12:00:00+05:30"),
    )

    @Test fun `DC-03b the upgrade changes the dates of late-night entries and nothing else`() = runBlocking {
        oldDatabase(foods, drinks)
        upgraded { db ->
            val moved = setOf("midnight", "late", "abroad", "linked", "alone")
            assertEquals(foods.map { if (it.id in moved) it.copy(date = "2026-12-08") else it }.sortedBy { it.id },
                db.backupDao().entries().sortedBy { it.id })
            assertEquals(drinks.map { if (it.id in moved) it.copy(date = "2026-12-08") else it }.sortedBy { it.id },
                db.drinkDao().all().sortedBy { it.id })
            assertEquals("2026-12-07", db.dayDao().message("turn")?.date)
            assertEquals("2026-12-07", db.dayDao().conversation("day:2026-12-07")?.daily_date)
        }
    }

    @Test fun `DC-03b moved rows wait for the next Drive backup, so an old copy cannot stay the newest`() = runBlocking {
        oldDatabase(foods, drinks)
        val triggers = java.io.File("src/main/assets/sync_triggers.sql").readText().split("-- next statement").map(String::trim).filter(String::isNotEmpty)
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { triggers.forEach(it::execSQL) }
        upgraded { db ->
            assertEquals(setOf("midnight", "late", "abroad", "linked", "alone"), db.syncOutbox().pending().map { it.row_id }.toSet())
        }
    }

    @Test fun `DC-03b running it twice gives the same rows`() = runBlocking {
        oldDatabase(foods, drinks)
        val once = upgraded { it.backupDao().entries() to it.drinkDao().all() }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.version = 13 }
        assertEquals(once, upgraded { it.backupDao().entries() to it.drinkDao().all() })
        assertEquals("opened again without a step", once, upgraded { it.backupDao().entries() to it.drinkDao().all() })
    }

    @Test fun `DC-03b a failure changes nothing and the next start tries again`() = runBlocking {
        oldDatabase(foods, drinks)
        val broken = gate(object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) { calendarDayMigration().migrate(db); error("Invented failure") }
        })
        assertFalse(broken.open())
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(13, db.version)
            db.rawQuery("SELECT COUNT(*) FROM food_entry WHERE date = '2026-12-07'", null).use { it.moveToFirst(); assertEquals(4, it.getInt(0)) }
        }
        assertEquals("2026-12-08", upgraded { it.dayDao().entry("midnight") }?.date)
    }

    @Test fun `DC-03b an open edit still matches the entry it changes`() = runBlocking {
        val original = foods.first()
        val edit = original.copy(id = "edit", quantity = 2.0, status = "proposed", hc_record_id = null, hc_version = 1,
            synced_at = null, edit_snapshot = Json.encodeToString(original))
        val damaged = food("damaged", "2026-12-07", "2026-12-07T20:00:00+05:30", snapshot = "not json")
        oldDatabase(listOf(original, edit, damaged))
        upgraded { db ->
            val row = requireNotNull(db.dayDao().entry("edit"))
            assertEquals("2026-12-08", row.date)
            assertTrue(requireNotNull(row.editOriginal()).matchesEditTarget(db.dayDao().entry("midnight")))
            assertEquals(damaged, db.dayDao().entry("damaged"))
        }
    }

    @Test fun `DC-03b the rule for restored rows matches the upgrade`() {
        assertEquals("2026-12-08", foods.first().onOwnDate().date)
        assertEquals("2026-12-08", drinks.first().onOwnDate().date)
        assertSame(foods[2], foods[2].onOwnDate())
        assertNull(LateNightDate.corrected("2026-12-08", foods.first().eaten_at, foods.first().eaten_at_offset))
    }
}
