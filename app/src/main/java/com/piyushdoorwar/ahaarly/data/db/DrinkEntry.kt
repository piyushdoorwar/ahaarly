package com.piyushdoorwar.ahaarly.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Entity(tableName = "drink_entry", indices = [Index("date"), Index("foodEntryId", unique = true), Index("proposalMessageId")])
@Serializable
data class DrinkEntry(
    @PrimaryKey val id: String,
    val date: String,
    val consumedAt: Long,
    val offsetSeconds: Int,
    val label: String,
    val plainWater: Boolean,
    val volumeMl: Double,
    val foodEntryId: String? = null,
    val proposalMessageId: String? = null,
    val status: String = "local",
    val syncVersion: Long = 1,
    val mayBeSynced: Boolean = false,
    val syncError: String? = null,
)

@Dao
interface DrinkDao {
    @Query("SELECT * FROM drink_entry WHERE date BETWEEN :first AND :last ORDER BY consumedAt")
    fun observeRange(first: String, last: String): Flow<List<DrinkEntry>>

    @Query("SELECT * FROM drink_entry ORDER BY consumedAt")
    suspend fun all(): List<DrinkEntry>

    /** DH-30: the latest consumed instant of a logged drink (DH-11), for the water reminder. */
    @Query("SELECT MAX(consumedAt) FROM drink_entry WHERE status NOT IN ('proposed', 'pending_delete')")
    suspend fun latestLoggedConsumedAt(): Long?

    /** DH-31: changes when a logged drink is added or edited, to clear a posted reminder. */
    @Query("SELECT COUNT(*) || ':' || IFNULL(MAX(consumedAt), 0) FROM drink_entry WHERE status NOT IN ('proposed', 'pending_delete')")
    fun observeLoggedMarker(): Flow<String>

    /** DH-30: a day's logged drinks, for the fluids target check. */
    @Query("SELECT * FROM drink_entry WHERE date = :day AND status NOT IN ('proposed', 'pending_delete')")
    suspend fun loggedOn(day: String): List<DrinkEntry>

    @Query("SELECT id FROM drink_entry WHERE status NOT IN ('proposed', 'pending_delete')")
    suspend fun loggedIds(): List<String>

    @Query("SELECT * FROM drink_entry WHERE id = :id")
    suspend fun entry(id: String): DrinkEntry?

    @Query("SELECT * FROM drink_entry WHERE foodEntryId = :id")
    fun observeLinked(id: String): Flow<DrinkEntry?>

    @Query("SELECT * FROM drink_entry WHERE date = :day AND foodEntryId IS NOT NULL")
    fun observeLinkedOn(day: String): Flow<List<DrinkEntry>>

    @Query("SELECT * FROM drink_entry WHERE foodEntryId IN (:ids) AND status NOT IN ('proposed', 'pending_delete')")
    fun observeLinkedForEdits(ids: List<String>): Flow<List<DrinkEntry>>

    @Query("SELECT * FROM drink_entry WHERE foodEntryId = :id")
    suspend fun linked(id: String): DrinkEntry?

    @Query("SELECT * FROM drink_entry WHERE proposalMessageId = :message")
    suspend fun proposal(message: String): List<DrinkEntry>

    @Query("SELECT drink_entry.* FROM drink_entry JOIN message ON message.id = drink_entry.proposalMessageId WHERE message.chat_id = :chat ORDER BY drink_entry.consumedAt")
    fun observeChat(chat: String): Flow<List<DrinkEntry>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: DrinkEntry): Long

    @Insert
    suspend fun restore(entries: List<DrinkEntry>)

    @Update
    suspend fun update(entry: DrinkEntry)

    @Query("DELETE FROM drink_entry WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM drink_entry WHERE proposalMessageId = :message AND status = 'proposed'")
    suspend fun discard(message: String)

    /** LK-102: drink rows from this chat that are more than a proposal keep the chat. */
    @Query("""SELECT COUNT(*) FROM drink_entry WHERE status != 'proposed'
        AND proposalMessageId IN (SELECT id FROM message WHERE chat_id = :chat)""")
    suspend fun keptInChat(chat: String): Int

    @Query("""DELETE FROM drink_entry WHERE status = 'proposed'
        AND proposalMessageId IN (SELECT id FROM message WHERE chat_id = :chat)""")
    suspend fun deleteChatProposals(chat: String)

    @Query("DELETE FROM drink_entry")
    suspend fun clear()
}

/** DH-14: changing a linked food's consumed serving or time carries through to its fluid row. */
fun DrinkEntry.withFoodEdit(original: FoodEntry, edited: FoodEntry): DrinkEntry {
    val newVolume = if (original.quantity != edited.quantity || original.unit != edited.unit) {
        when (edited.unit.trim().lowercase()) {
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> edited.quantity
            "l", "liter", "liters", "litre", "litres" -> edited.quantity * 1000
            else -> volumeMl
        }
    } else volumeMl
    return copy(date = edited.date, consumedAt = edited.eaten_at, offsetSeconds = edited.eaten_at_offset, volumeMl = newVolume)
}
