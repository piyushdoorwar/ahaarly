package com.piyushdoorwar.ahaarly.smoke

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.piyushdoorwar.ahaarly.data.db.DatabaseProblem
import com.piyushdoorwar.ahaarly.data.db.DatabaseState
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** QR-03 on a real Android SQLite: before this, each of these files was deleted and an empty log opened. */
@RunWith(AndroidJUnit4::class)
class DamagedDatabaseInstrumentedTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SmokeApplication
    private val file: File get() = app.getDatabasePath("ahaarly.db")
    private val recovery get() = File(app.noBackupFilesDir, "database-recovery")

    @After fun clean() {
        app.deleteDatabase("ahaarly.db")
        recovery.deleteRecursively()
    }

    private fun damagedFile(damage: RandomAccessFile.() -> Unit): ByteArray {
        clean()
        val gate = app.createContainer().databaseGate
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
            val gate = app.createContainer().databaseGate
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
        app.createContainer().let { source ->
            assertTrue(source.databaseGate.open())
            source.database.drinkDao().insert(DrinkEntry("restored", "2026-12-01", 1, 0, "Invented drink", false, 250.0))
            source.backup.export(backup)
            source.database.close()
        }
        val bytes = damagedFile { setLength(length() / 2) }
        val container = app.createContainer()
        assertFalse(container.databaseGate.open())
        val preview = container.databaseRecovery.inspect(android.net.Uri.fromFile(backup))
        assertArrayEquals(bytes, file.readBytes())
        assertTrue(container.databaseRecovery.restore(preview))
        assertEquals(listOf("restored"), container.database.drinkDao().all().map { it.id })
        // New writes reach the sync triggers, so Drive backup sees them.
        container.database.drinkDao().insert(DrinkEntry("later", "2026-12-01", 2, 0, "Invented drink", false, 250.0))
        assertTrue(container.database.syncOutbox().pending().any { it.row_id == "later" })
        container.database.close()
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
