package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import android.net.Uri
import androidx.health.connect.client.records.NutritionRecord
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.storage.NotEnoughSpace
import com.piyushdoorwar.ahaarly.core.storage.STORAGE_FULL_SAVE
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.backup.writePickedDocument
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** QR-02: a real SQLite "disk is full", made by capping the database at its present size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class StorageFullTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(app, AhaarlyDatabase::class.java).build()
    private val settings = MutableStateFlow(Settings(photoDays = 7, hydrationSync = true))
    private val health = NoWrites()
    private val drinks = DrinkRepository(db, health, settings)
    private val sync = EntrySyncRepository(db.dayDao(), health, settings, drinks)

    @After fun close() = db.close()

    private fun fillUp() = db.openHelper.writableDatabase.query("PRAGMA max_page_count = 1").use { it.moveToFirst() }
    private val big = "Invented ".repeat(4_000)

    private suspend fun fails(work: suspend () -> Unit) {
        val error = try { work(); null } catch (e: Exception) { e }
        assertNotNull(error)
        assertEquals(STORAGE_FULL_SAVE, StorageSpace.saveFailure(error, "other"))
    }

    @Test fun `QR-02 a food that cannot be written leaves no row and sends nothing`() = runBlocking {
        fillUp()
        val food = FoodEntry("food", "2026-12-10", 1, 0, "lunch", big, null, 100.0, "g", 100.0, 5.0, 11.0, 4.0, null, "{}",
            "high", null, proposal_message_id = null, created_at = 1, updated_at = 1)
        var saved = false
        fails { sync.approveNew(food, ZoneOffset.UTC, { false }) { saved = true } }
        assertFalse(saved)
        assertNull(db.dayDao().entry("food"))
        assertEquals(0, health.calls)
    }

    @Test fun `QR-02 a drink that cannot be written leaves no row and sends nothing`() = runBlocking {
        fillUp()
        var saved = false
        fails { drinks.save(DrinkEntry("drink", "2026-12-10", 1, 0, big, false, 250.0)) { saved = true } }
        assertFalse(saved)
        assertTrue(db.drinkDao().all().isEmpty())
        assertEquals(0, health.calls)
    }

    @Test fun `QR-02 a message that cannot be written leaves no row`() = runBlocking {
        fillUp()
        fails { db.dayDao().insert(ChatMessage("m", "2026-12-10", "user", big, api_content = "[]", created_at = 1, chat_id = "chat")) }
        assertNull(db.dayDao().message("m"))
    }

    @Test fun `QR-02 an export or import without room stops before writing and says how much is needed`() = runBlocking {
        val store = SettingsStore(app)
        val file = File(app.cacheDir, "qr02.json").apply { delete() }
        val full = BackupRepository(app, db, store, PhotoStore(app)) { 1_000_000 }
        val roomy = BackupRepository(app, db, store, PhotoStore(app)) { 1_000_000_000 }
        val error = runCatching { full.export(file) }.exceptionOrNull()
        assertTrue(error is NotEnoughSpace)
        assertFalse(file.exists())
        assertTrue(runCatching { full.requireSnapshotSpace(withPhotos = true) }.exceptionOrNull() is NotEnoughSpace)
        roomy.export(file)
        assertTrue(runCatching { full.inspect(file) }.exceptionOrNull() is NotEnoughSpace)
        val preview = roomy.inspect(file)
        db.drinkDao().insert(DrinkEntry("kept", "2026-12-10", 1, 0, "Invented", false, 250.0))
        val current = preview.copy(missingLogEntries = 1)
        assertTrue(runCatching { full.restore(current) }.exceptionOrNull() is NotEnoughSpace)
        assertEquals(listOf("kept"), db.drinkDao().all().map { it.id })
        assertTrue("The inspected backup is still there to retry", current.staging.isDirectory)
        roomy.discard(current)
        Unit
    }

    @Test fun `QR-02 a failed export removes its own file but not an older one it never opened`() = runBlocking {
        val file = File(app.cacheDir, "qr02-picked.json")
        val uri = Uri.fromFile(file)
        var deleted = 0
        suspend fun failing(opens: Boolean) = assertTrue(runCatching {
            writePickedDocument(app, uri, { deleted++ }) { open ->
                if (opens) open().use { it.write(1) }
                throw NotEnoughSpace(1)
            }
        }.exceptionOrNull() is NotEnoughSpace)
        file.writeText("older backup")
        failing(opens = false)
        assertEquals("older backup", file.readText())
        assertEquals(0, deleted)
        file.writeText("") // What the picker makes for a new file.
        failing(opens = false)
        assertEquals(1, deleted)
        failing(opens = true)
        assertEquals(2, deleted)
    }

    @Test fun `BK-30 an export is offered only when a restore would take something away`() = runBlocking {
        val backup = BackupRepository(app, db, SettingsStore(app), PhotoStore(app))
        assertFalse(backup.hasDataToExport())
        val drink = DrinkEntry("d", "2026-12-10", 1, 0, "Invented", false, 250.0, status = DRINK_PROPOSED)
        db.drinkDao().insert(drink)
        assertFalse(backup.hasDataToExport())
        db.drinkDao().update(drink.copy(status = DRINK_LOCAL))
        assertTrue(backup.hasDataToExport())
        db.drinkDao().clear()
        db.dayDao().insert(ChatMessage("m", "2026-12-10", "user", "Hello", api_content = "[]", created_at = 1, chat_id = "chat"))
        assertTrue(backup.hasDataToExport())
    }

    private class NoWrites : HealthSyncGateway {
        var calls = 0
        override val writePermission = "nutrition-write"
        override val readPermission = "nutrition-read"
        override val hydrationWritePermission = "hydration-write"
        override val ownPackageName = "com.example.fixture"
        override fun availability() = HealthConnectGateway.Availability.AVAILABLE
        override suspend fun grantedPermissions() = setOf(writePermission, hydrationWritePermission)
        override suspend fun hasWritePermission() = true
        override suspend fun write(items: List<FoodItem>): List<String> { calls++; return emptyList() }
        override suspend fun delete(clientId: String) { calls++ }
        override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> = emptyList()
        override suspend fun writeDrink(drink: DrinkEntry) { calls++ }
        override suspend fun deleteDrink(id: String) { calls++ }
    }
}
