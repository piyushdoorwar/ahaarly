package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import android.net.Uri
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.database.sqlite.SQLiteDatabase
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.time.Duration
import java.time.Instant
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** QR-03: a damaged database is never thrown away, whichever choice is made. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class DatabaseGateTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val file = app.getDatabasePath(DatabaseGate.NAME)
    private val folder = File(app.noBackupFilesDir, "database-recovery")
    private val reports = mutableListOf<DatabaseProblem>()
    private var now = Instant.parse("2026-12-26T10:00:00Z")
    // JVM tests cannot read the app's SQL assets; the device test runs the real steps.
    private fun gate(vararg migrations: Migration) = DatabaseGate(app, { reports += it }, { now }) { addMigrations(*migrations) }
    private fun drink(id: String) = DrinkEntry(id, "2026-12-01", 1, 0, "Invented drink", false, 250.0)

    @Before fun clean() {
        file.parentFile!!.listFiles().orEmpty().forEach(File::delete)
        folder.deleteRecursively()
    }

    private suspend fun healthy(rows: Int = 300) = gate().let { gate ->
        assertTrue(gate.open())
        repeat(rows) { gate.database.drinkDao().insert(drink("d$it")) }
        gate.database.close()
    }

    private suspend fun damaged(): ByteArray {
        healthy()
        RandomAccessFile(file, "rw").use { it.setLength(it.length() / 2) }
        return file.readBytes()
    }

    @Test fun `QR-03 a truncated file is kept, reported by kind, and still kept after Retry`() = runBlocking {
        val bytes = damaged()
        val gate = gate()
        assertFalse(gate.open())
        assertEquals(DatabaseState.Unusable(DatabaseProblem.DAMAGED), gate.state.value)
        assertFalse(gate.retry())
        assertArrayEquals(bytes, file.readBytes())
        // The next start goes straight to the screen and does not count the same damage again.
        assertFalse(gate().open())
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(listOf(DatabaseProblem.DAMAGED), reports)
    }

    @Test fun `QR-03 damage met while the app is in use is kept and shown at the next start`() = runBlocking {
        healthy()
        val gate = gate()
        assertTrue(gate.open())
        // The first pages stay whole, so only reading the rows finds it.
        RandomAccessFile(file, "rw").use { it.seek(4096L * 4); it.write(ByteArray((it.length() - 4096 * 4).toInt()) { 7 }) }
        val bytes = file.readBytes()
        assertTrue(runCatching { gate.database.drinkDao().all() }.isFailure)
        assertEquals(DatabaseState.Unusable(DatabaseProblem.DAMAGED), gate.state.value)
        assertFalse(gate().open())
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(listOf(DatabaseProblem.DAMAGED), reports)
    }

    @Test fun `QR-03 damage a background job met asks for a new process before any restore`() = runBlocking {
        healthy()
        val gate = gate()
        assertTrue(gate.open())
        RandomAccessFile(file, "rw").use { it.seek(4096L * 4); it.write(ByteArray((it.length() - 4096 * 4).toInt()) { 7 }) }
        assertTrue(runCatching { gate.database.drinkDao().all() }.isFailure)
        // The screen opens only now, when the state is already Unusable.
        assertNotNull(withTimeoutOrNull(5_000) { gate.awaitDamageInUse() })
        // A process that never used the data shows the choices and does not start again.
        val next = gate()
        assertFalse(next.open())
        assertNull(withTimeoutOrNull(200) { next.awaitDamageInUse() })
    }

    @Test fun `QR-03 Retry opens the same data once the file is whole again`() = runBlocking {
        healthy()
        val whole = file.readBytes()
        RandomAccessFile(file, "rw").use { it.setLength(it.length() / 2) }
        val gate = gate()
        assertFalse(gate.open())
        file.writeBytes(whole)
        assertTrue(gate.retry())
        assertEquals(300, gate.database.drinkDao().all().size)
        gate.database.close()
        assertTrue(gate().open())
    }

    @Test fun `QR-03 a failed upgrade step keeps the file and offers the screen`() = runBlocking {
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE keep_me (id TEXT)"); it.execSQL("INSERT INTO keep_me VALUES ('row')"); it.version = 12
        }
        val gate = gate(object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM keep_me")
                db.execSQL("ALTER TABLE no_such_table ADD COLUMN x TEXT")
            }
        })
        assertFalse(gate.open())
        assertEquals(DatabaseState.Unusable(DatabaseProblem.UPGRADE_FAILED), gate.state.value)
        assertFalse(gate.retry())
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(12, db.version)
            db.rawQuery("SELECT id FROM keep_me", null).use { assertTrue(it.moveToFirst()); assertEquals("row", it.getString(0)) }
        }
    }

    @Test fun `QR-03 Save a copy holds the damaged bytes and leaves the file`() = runBlocking {
        val bytes = damaged()
        val gate = gate()
        gate.open()
        val copy = ByteArrayOutputStream().also(gate.files::copyTo)
        ZipInputStream(ByteArrayInputStream(copy.toByteArray())).use { zip ->
            assertEquals(DatabaseGate.NAME, zip.nextEntry.name)
            assertArrayEquals(bytes, zip.readBytes())
        }
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test fun `QR-03 a restore moves the damaged file aside and keeps it for 30 days`() = runBlocking {
        val settings = SettingsStore(app)
        val photos = PhotoStore(app)
        val backup = File(app.cacheDir, "invented-backup.json")
        val source = gate()
        source.open()
        source.database.drinkDao().insert(drink("restored"))
        BackupRepository(app, source.database, settings, photos).export(backup)
        source.database.close()
        clean()

        val bytes = damaged()
        val gate = gate()
        assertFalse(gate.open())
        val recovery = DatabaseRecovery(app, gate, settings, photos, "1.0.0")
        val preview = recovery.inspect(Uri.fromFile(backup))
        assertArrayEquals("Reading a backup leaves the damaged file", bytes, file.readBytes())
        assertTrue(recovery.restore(preview))
        assertEquals(DatabaseState.Ready, gate.state.value)
        assertEquals(listOf("restored"), gate.database.drinkDao().all().map { it.id })
        assertTrue(gate.takeRestored())
        assertFalse(gate.takeRestored())
        gate.database.close()

        fun kept() = folder.listFiles().orEmpty().filter(File::isDirectory)
        assertArrayEquals(bytes, File(kept().single(), DatabaseGate.NAME).readBytes())
        now += Duration.ofDays(30) - Duration.ofMinutes(1)
        gate().run { assertTrue(open()); database.close() }
        assertEquals(1, kept().size)
        now += Duration.ofMinutes(1)
        gate().run { assertTrue(open()); assertEquals(1, database.drinkDao().all().size); database.close() }
        assertEquals(0, kept().size)
    }

    @Test fun `QR-03 a backup that cannot be read changes nothing`() = runBlocking {
        val bytes = damaged()
        val gate = gate()
        gate.open()
        val recovery = DatabaseRecovery(app, gate, SettingsStore(app), PhotoStore(app), "1.0.0")
        val broken = File(app.cacheDir, "broken.json").apply { writeText("{\"format\":\"other\"}") }
        assertTrue(runCatching { recovery.inspect(Uri.fromFile(broken)) }.isFailure)
        recovery.reset()
        assertArrayEquals(bytes, file.readBytes())
        assertFalse(gate.files.restored.exists())
    }

    @Test fun `QR-03 a restore cut short at any step is finished or dropped at the next start`() {
        fun files() = DatabaseFiles(file, folder)
        file.parentFile!!.mkdirs()
        // Before the restore was complete: the half-built copy goes, the damaged file stays.
        file.writeText("damaged"); files().restored.writeText("half")
        assertFalse(files().resume())
        assertEquals("damaged", file.readText())
        assertFalse(files().restored.exists())
        // Complete but not yet swapped.
        folder.mkdirs()
        files().restored.writeText("restored"); File(folder, "restored").writeText("kept-5")
        assertTrue(files().resume())
        assertEquals("restored", file.readText())
        assertEquals("damaged", File(folder, "kept-5/ahaarly.db").readText())
        // Moved aside, then stopped before the new file took its place.
        clean(); folder.mkdirs(); File(folder, "kept-5").mkdirs()
        File(folder, "kept-5/ahaarly.db").writeText("damaged"); files().restored.writeText("restored")
        File(folder, "restored").writeText("kept-5")
        assertTrue(files().resume())
        assertEquals("restored", file.readText())
        assertEquals("damaged", File(folder, "kept-5/ahaarly.db").readText())
        // Swapped, then stopped before the marker went: the restored file is not moved again.
        File(folder, "restored").writeText("kept-5")
        assertTrue(files().resume())
        assertEquals("restored", file.readText())
        assertFalse(files().resume())
    }
}
