package com.piyushdoorwar.ahaarly.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "message", indices = [Index("date")])
data class ChatMessage(
    @PrimaryKey val id: String,
    val date: String,
    val role: String,
    val text: String?,
    val image_paths: String? = null,
    val api_content: String,
    val awaiting_reply: Boolean = false,
    val created_at: Long,
)

@Entity(tableName = "food_entry", indices = [Index("date"), Index("proposal_message_id")])
data class FoodEntry(
    @PrimaryKey val id: String,
    val date: String,
    val eaten_at: Long,
    val eaten_at_offset: Int,
    val meal_type: String,
    val name: String,
    val brand: String?,
    val quantity: Double,
    val unit: String,
    val kcal: Double,
    val protein_g: Double,
    val carbs_g: Double,
    val fat_g: Double,
    val fiber_g: Double,
    val nutrients: String,
    val confidence: String,
    val note: String?,
    val source: String = "claude",
    val proposal_message_id: String?,
    val my_food_id: String? = null,
    val status: String = "proposed",
    val hc_record_id: String? = null,
    val hc_version: Long = 1,
    val synced_at: Long? = null,
    val sync_error: String? = null,
    val created_at: Long,
    val updated_at: Long,
)

@Entity(tableName = "usage_log")
data class UsageRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val created_at: Long,
    val purpose: String,
    val date: String?,
    val model: String,
    val input_tokens: Long,
    val output_tokens: Long,
    val cache_creation_tokens: Long,
    val cache_read_tokens: Long,
    val stop_reason: String?,
    val request_id: String?,
)

@Dao
interface DayDao {
    @Query("SELECT * FROM message WHERE date = :day ORDER BY rowid")
    fun observeMessages(day: String): Flow<List<ChatMessage>>

    @Query("SELECT * FROM message WHERE date = :day ORDER BY rowid")
    suspend fun messages(day: String): List<ChatMessage>

    @Query("SELECT * FROM food_entry WHERE date = :day ORDER BY eaten_at, rowid")
    fun observeEntries(day: String): Flow<List<FoodEntry>>

    @Query("SELECT * FROM food_entry WHERE date = :day ORDER BY rowid")
    suspend fun entries(day: String): List<FoodEntry>

    @Insert suspend fun insert(message: ChatMessage)
    @Update suspend fun update(message: ChatMessage)
    @Insert suspend fun insertEntries(entries: List<FoodEntry>)
    @Insert suspend fun insertUsage(row: UsageRow)
    @Update suspend fun updateEntries(entries: List<FoodEntry>)

    @Query("DELETE FROM food_entry WHERE id = :id AND status = 'proposed'")
    suspend fun removeProposalItem(id: String)

    @Query("DELETE FROM food_entry WHERE proposal_message_id = :messageId AND status = 'proposed'")
    suspend fun discardProposal(messageId: String)

    @Query("SELECT * FROM usage_log ORDER BY created_at DESC, id DESC")
    fun observeUsage(): Flow<List<UsageRow>>

    @Query("DELETE FROM usage_log")
    suspend fun clearUsage()
}

@Database(entities = [ChatMessage::class, FoodEntry::class, UsageRow::class], version = 1)
abstract class AhaarlyDatabase : RoomDatabase() {
    abstract fun dayDao(): DayDao
}
