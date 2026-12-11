package com.piyushdoorwar.ahaarly.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** DS-01: a durable, coalesced queue. No nutrition, messages, credentials or images in it. */
@Entity(tableName = "sync_outbox", primaryKeys = ["table_name", "row_id"])
internal data class SyncChange(
    val table_name: String,
    val row_id: String,
    val operation: String,
    val changed_at: Long,
)

/** DS-03: persists beyond outbox acknowledgement and process restart. */
@Entity(tableName = "sync_clock")
internal data class SyncClock(@PrimaryKey val id: Int = 1, val last_change: Long)

/** Projection of only BK-08's backed-up settings, reconciled from DataStore. */
@Entity(tableName = "sync_setting")
internal data class SyncSetting(@PrimaryKey val id: String, val data: String)

internal data class PendingSyncChanges(val count: Int, val latest: Long?, val oldest: Long?)

@Dao
internal interface SyncOutboxDao {
    @Query("SELECT COUNT(*) AS count, MAX(changed_at) AS latest, MIN(changed_at) AS oldest FROM sync_outbox")
    fun observePending(): Flow<PendingSyncChanges>

    @Query("SELECT * FROM sync_outbox ORDER BY changed_at, table_name, row_id")
    suspend fun pending(): List<SyncChange>

    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun observePendingCount(): Flow<Int>

    // Acknowledge exactly the version uploaded; never erase a newer write to that row.
    @Query("DELETE FROM sync_outbox WHERE table_name = :table AND row_id = :rowId AND changed_at = :changeTime")
    suspend fun acknowledge(table: String, rowId: String, changeTime: Long): Int

    @Query("UPDATE sync_clock SET last_change = max(last_change, :applied) WHERE id = 1")
    suspend fun observeAppliedTime(applied: Long)

    @Query("""UPDATE sync_clock SET last_change = max(last_change + 1,
        CAST(strftime('%s','now') AS INTEGER) * 1000 + CAST(substr(strftime('%f','now'),4,3) AS INTEGER)) WHERE id = 1""")
    suspend fun reserveTime()

    @Query("SELECT last_change FROM sync_clock WHERE id = 1")
    suspend fun lastChangeTime(): Long

    @Query("DELETE FROM sync_outbox WHERE changed_at <= :through")
    suspend fun acknowledgeThrough(through: Long): Int

    @Query("SELECT * FROM sync_setting ORDER BY id")
    suspend fun settings(): List<SyncSetting>

    @Query("SELECT * FROM sync_setting WHERE id = :id")
    suspend fun setting(id: String): SyncSetting?

    @Query("SELECT * FROM my_food WHERE id = :id")
    suspend fun food(id: String): StoredFood?

    @Query("SELECT * FROM usage_log WHERE uid = :uid")
    suspend fun usage(uid: String): UsageRow?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSetting(setting: SyncSetting): Long

    @Query("UPDATE sync_setting SET data = :data WHERE id = :id AND data IS NOT :data")
    suspend fun updateSetting(id: String, data: String): Int
}
