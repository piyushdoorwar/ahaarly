package com.piyushdoorwar.ahaarly.smoke

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.db.DatabaseGate
import com.piyushdoorwar.ahaarly.data.db.DatabaseProblem
import com.piyushdoorwar.ahaarly.data.db.DatabaseRecovery
import com.piyushdoorwar.ahaarly.data.db.DatabaseState
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** QR-03 on a real Android SQLite: before this, each of these files was deleted and an empty log opened. */
@RunWith(AndroidJUnit4::class)
class DamagedDatabaseInstrumentedTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val folder = File(app.cacheDir, "qr03")
    /** The navigation tests keep the app's own database open in this process, so these files live apart. */
    private val context = object : ContextWrapper(app) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String) = File(folder, "databases/$name").also { it.parentFile?.mkdirs() }
        override fun getNoBackupFilesDir() = File(folder, "no_backup").also(File::mkdirs)
    }
    private val file get() = context.getDatabasePath(DatabaseGate.NAME)
    private val recovery get() = File(context.noBackupFilesDir, "database-recovery")
    private val settings = SettingsStore(app)
    private val photos = PhotoStore(app)
    private fun gate() = DatabaseGate(context)

    @Before @After fun clean() { folder.deleteRecursively() }

    private fun damagedFile(damage: RandomAccessFile.() -> Unit): ByteArray {
        clean()
        val gate = gate()
        runBlocking {
            assertTrue(gate.open())
            repeat(300) { gate.database.drinkDao().insert(DrinkEntry("d$it", "2026-12-01", it.toLong(), 0,
                "Invented drink $it", false, 250.0)) }
        }
        gate.database.close()
        RandomAccessFile(file, "rw").use(damage)
        return file.readBytes()
    }

    private fun keeps(damage: RandomAccessFile.() -> Unit) {
        val bytes = damagedFile(damage)
        repeat(2) {
            val gate = gate()
            runBlocking {
                assertFalse(gate.open())
                assertEquals(DatabaseState.Unusable(DatabaseProblem.DAMAGED), gate.state.value)
                assertFalse(gate.retry())
            }
            assertArrayEquals(bytes, file.readBytes())
        }
    }

    /** The real migrations, triggers and backup reader; the damaged bytes are kept aside. */
    @Test fun qr03ARestoreReplacesTheDataAndKeepsTheDamagedFile() = runBlocking {
        clean()
        val backup = File(app.cacheDir, "qr03-backup.json")
        gate().let { source ->
            assertTrue(source.open())
            source.database.drinkDao().insert(DrinkEntry("restored", "2026-12-01", 1, 0, "Invented drink", false, 250.0))
            BackupRepository(context, source.database, settings, photos).export(backup)
            source.database.close()
        }
        val bytes = damagedFile { setLength(length() / 2) }
        val gate = gate()
        val repair = DatabaseRecovery(context, gate, settings, photos, "1.0.0")
        assertFalse(gate.open())
        val preview = repair.inspect(android.net.Uri.fromFile(backup))
        assertArrayEquals(bytes, file.readBytes())
        assertTrue(repair.restore(preview))
        assertEquals(listOf("restored"), gate.database.drinkDao().all().map { it.id })
        // New writes reach the sync triggers, so Drive backup sees them.
        gate.database.drinkDao().insert(DrinkEntry("later", "2026-12-01", 2, 0, "Invented drink", false, 250.0))
        assertTrue(gate.database.syncOutbox().pending().any { it.row_id == "later" })
        gate.database.close()
        val kept = recovery.listFiles().orEmpty().single { it.isDirectory }
        assertArrayEquals(bytes, File(kept, "ahaarly.db").readBytes())
        backup.delete()
        Unit
    }

    @Test fun qr03HalfAFileIsKept() = keeps { setLength(length() / 2) }
    @Test fun qr03OnePageIsKept() = keeps { setLength(4096) }
    @Test fun qr03FiftyBytesAreKept() = keeps { setLength(50) }
    @Test fun qr03ABrokenHeaderIsKept() = keeps { seek(0); write(ByteArray(100) { 7 }) }
}
