package com.piyushdoorwar.ahaarly.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Why the data cannot be opened; the code is all that diagnostics ever see (OB-07). */
internal enum class DatabaseProblem(val code: String) {
    DAMAGED("db_damaged"), UPGRADE_FAILED("db_upgrade_failed"), OPEN_FAILED("db_open_failed"),
}

internal sealed interface DatabaseState {
    data object Checking : DatabaseState
    data object Ready : DatabaseState
    data class Unusable(val problem: DatabaseProblem) : DatabaseState
}

/** QR-03: the app's one database. It is opened here before anything uses it, and never deleted on damage. */
internal class DatabaseGate(
    private val context: Context,
    private val report: (DatabaseProblem) -> Unit = {},
    private val now: () -> Instant = Instant::now,
    private val steps: RoomDatabase.Builder<AhaarlyDatabase>.() -> RoomDatabase.Builder<AhaarlyDatabase> = { withAppMigrations(context) },
) {
    val files = DatabaseFiles(context.getDatabasePath(NAME), File(context.noBackupFilesDir, "database-recovery"))
    private val mutex = Mutex()
    private val _state = MutableStateFlow<DatabaseState>(DatabaseState.Checking)
    val state = _state.asStateFlow()
    private var instance: AhaarlyDatabase? = null
    @Volatile private var upgradeFailed = false
    @Volatile private var restored = false
    @Volatile private var used = false

    /** Built on first use. A closed or failed one is replaced, so do not keep it before the gate is ready. */
    val database: AhaarlyDatabase
        get() = synchronized(this) { instance ?: build(NAME, ::damaged).also { instance = it } }

    suspend fun awaitReady() { state.first { it == DatabaseState.Ready } }

    /**
     * Returns when damage is met in a process that has used the data, even if no screen was open then. Its
     * repositories still hold the old database, so nothing may be restored before the process starts again.
     */
    suspend fun awaitDamageInUse() {
        if (!used) awaitReady()
        state.first { it is DatabaseState.Unusable }
    }

    /** True once the data can be used. Asks again only after [retry] or a restore. */
    suspend fun open(): Boolean = attempt(retry = false)

    suspend fun retry(): Boolean = attempt(retry = true)

    /** One restore from the recovery screen has replaced the data; old drafts must not survive it. */
    fun takeRestored(): Boolean = restored.also { restored = false }

    private suspend fun attempt(retry: Boolean): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (_state.value == DatabaseState.Ready) return@withLock true
            if (_state.value is DatabaseState.Unusable && !retry) return@withLock false
            try {
                if (files.resume()) restored = true
                runCatching { files.removeExpired(now()) }
                // Seen damaged before, perhaps while the app was in use: only Retry looks again.
                if (files.markedDamaged && !retry) return@withLock fail(DatabaseProblem.DAMAGED, count = false)
                val checked = files.markedDamaged
                upgradeFailed = false
                val db = database.openHelper.writableDatabase
                if (checked) {
                    if (!intact(db)) return@withLock fail(DatabaseProblem.DAMAGED, count = false)
                    files.clearDamaged()
                }
                if (files.markedDamaged) return@withLock fail(DatabaseProblem.DAMAGED)
                used = true
                _state.value = DatabaseState.Ready
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail(when {
                    files.markedDamaged -> DatabaseProblem.DAMAGED
                    upgradeFailed -> DatabaseProblem.UPGRADE_FAILED
                    else -> DatabaseProblem.OPEN_FAILED
                }, count = !retry)
            }
        }
    }

    private fun fail(problem: DatabaseProblem, count: Boolean = true): Boolean {
        synchronized(this) {
            runCatching { instance?.close() }
            instance = null
        }
        _state.value = DatabaseState.Unusable(problem)
        if (count) report(problem)
        return false
    }

    private fun intact(db: SupportSQLiteDatabase): Boolean = db.query("PRAGMA quick_check(1)").use {
        it.moveToFirst() && it.getString(0).equals("ok", ignoreCase = true)
    }

    /** Called by SQLite on whichever thread met the damage, instead of deleting the file. */
    private fun damaged() {
        runCatching { files.markDamaged() }
        // In use: the screen changes at once and the process starts again on the recovery screen.
        if (_state.compareAndSet(DatabaseState.Ready, DatabaseState.Unusable(DatabaseProblem.DAMAGED)))
            report(DatabaseProblem.DAMAGED)
    }

    /** A second, empty database for a restore to fill while the damaged one stays where it is. */
    suspend fun openForRestore(): AhaarlyDatabase = withContext(Dispatchers.IO) {
        files.deleteRestored()
        build(files.restored.name) { }
    }

    /** The restore committed: the damaged file moves aside and the restored one takes its place. */
    suspend fun adopt(complete: AhaarlyDatabase): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(_state.value is DatabaseState.Unusable)
            complete.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            complete.close()
            files.swap(now())
            restored = true
        }
        retry()
    }

    private fun build(name: String, onDamage: () -> Unit): AhaarlyDatabase =
        Room.databaseBuilder(context, AhaarlyDatabase::class.java, name)
            .openHelperFactory(KeepDamagedFactory(onDamage) { upgradeFailed = true })
            .steps().build()

    companion object { const val NAME = "ahaarly.db" }
}

/** The default callback deletes a damaged file and starts empty; this one passes everything else through. */
private class KeepDamagedFactory(private val onDamage: () -> Unit, private val onUpgradeFailed: () -> Unit) :
    SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val room = configuration.callback
        val callback = object : SupportSQLiteOpenHelper.Callback(room.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = step {
                room.onUpgrade(db, oldVersion, newVersion)
            }
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = step {
                room.onDowngrade(db, oldVersion, newVersion)
            }
            override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
            override fun onCorruption(db: SupportSQLiteDatabase) = onDamage()

            private fun step(work: () -> Unit) = try { work() } catch (e: Exception) { onUpgradeFailed(); throw e }
        }
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context).name(configuration.name)
                .callback(callback).noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(false).build())
    }
}
