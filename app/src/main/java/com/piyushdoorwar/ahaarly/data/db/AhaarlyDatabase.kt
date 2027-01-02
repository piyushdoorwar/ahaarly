package com.piyushdoorwar.ahaarly.data.db

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Entity(tableName = "message", indices = [Index("date"), Index("chat_id")])
@Serializable
data class ChatMessage(
    @PrimaryKey val id: String,
    val date: String,
    val role: String,
    val text: String?,
    val image_paths: String? = null,
    val api_content: String,
    val awaiting_reply: Boolean = false,
    val created_at: Long,
    @ColumnInfo(defaultValue = "''") val chat_id: String = "",
    val reply_failure: String? = null,
    val proposal_resolution: String? = null,
    val ai_model: String? = null,
    val prompt_version: String? = null,
)

@Entity(tableName = "conversation")
@Serializable
data class Conversation(
    @PrimaryKey val id: String,
    val daily_date: String?,
    val created_at: Long,
    val last_used_at: Long,
    val title: String,
    val renamed: Boolean = false,
)

data class ChatSearchHit(val chat_id: String, val message_id: String, val title: String, val excerpt: String)

data class LoggedFoodName(val name: String, val count: Int)

@Entity(tableName = "my_food")
@Serializable
data class StoredFood(@PrimaryKey val id: String, val data: String, val updated_at: Long)

@Entity(tableName = "chat_action", indices = [Index("message_id")])
@Serializable
data class ChatActionRow(
    @PrimaryKey val id: String, val message_id: String, val type: String, val payload: String,
    val state: String = "ready",
)

@Entity(tableName = "food_entry", indices = [Index("date"), Index("proposal_message_id")])
@Serializable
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
    val fiber_g: Double?,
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
    val product_size: String? = null,
    val edit_snapshot: String? = null,
    /** AW-13: a pending row's ingredient text, until it is saved or discarded. Logged entries have none. */
    val ingredients: String? = null,
    /** LT-10: where the values came from, for the review badge; with the catalog row's version. */
    val basis: String? = null,
    val catalog_version: Int? = null,
    /** LT-10: the cited page of a web value. */
    val source_url: String? = null,
)

@Entity(tableName = "usage_log", indices = [Index("uid", unique = true)])
@Serializable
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
    /** MR-08: routing reason (`text`, `photo`, `escalation`, `title`); null on older rows. */
    val route: String? = null,
    val prompt_version: String? = null,
    /** DS-02: independent of the device-local auto-incrementing primary key. */
    @ColumnInfo(defaultValue = "''") val uid: String = java.util.UUID.randomUUID().toString(),
    /** HA-72, UL-07, HA-73: settled charge in micro-credits; device-local and excluded from backup and Drive sync. */
    @kotlinx.serialization.Transient val credits_micro: Long? = null,
)

@Entity(tableName = "backup_restore")
data class PendingBackupRestore(@PrimaryKey val id: Int = 1, val data: String)

@Dao
interface BackupDao {
    /** BK-30: what a restore would take away: a logged entry, a chat or a saved food. */
    @Query("""SELECT EXISTS(SELECT 1 FROM message) OR EXISTS(SELECT 1 FROM my_food)
        OR EXISTS(SELECT 1 FROM food_entry WHERE status IN ('confirmed', 'synced', 'sync_failed'))
        OR EXISTS(SELECT 1 FROM drink_entry WHERE status NOT IN ('proposed', 'pending_delete'))""")
    suspend fun hasDataToExport(): Boolean

    @Query("""SELECT EXISTS(SELECT 1 FROM message)
        OR EXISTS(SELECT 1 FROM food_entry) OR EXISTS(SELECT 1 FROM drink_entry)
        OR EXISTS(SELECT 1 FROM my_food) OR EXISTS(SELECT 1 FROM usage_log)""")
    suspend fun hasLocalData(): Boolean

    @Query("SELECT * FROM conversation ORDER BY rowid") suspend fun conversations(): List<Conversation>
    @Query("SELECT * FROM message ORDER BY rowid") suspend fun messages(): List<ChatMessage>
    @Query("SELECT * FROM food_entry ORDER BY rowid") suspend fun entries(): List<FoodEntry>
    @Query("SELECT id FROM food_entry WHERE status IN ('confirmed', 'synced', 'sync_failed')")
    suspend fun loggedFoodIds(): List<String>
    @Query("SELECT * FROM chat_action ORDER BY rowid") suspend fun actions(): List<ChatActionRow>
    @Query("SELECT * FROM usage_log ORDER BY id") suspend fun usage(): List<UsageRow>

    @Query("DELETE FROM conversation") suspend fun clearConversations()
    @Query("DELETE FROM message") suspend fun clearMessages()
    @Query("DELETE FROM food_entry") suspend fun clearEntries()
    @Query("DELETE FROM my_food") suspend fun clearFoods()
    @Query("DELETE FROM chat_action") suspend fun clearActions()

    @Insert suspend fun insertConversations(rows: List<Conversation>)
    @Insert suspend fun insertMessages(rows: List<ChatMessage>)
    @Insert suspend fun insertFoods(rows: List<StoredFood>)
    @Insert suspend fun insertActions(rows: List<ChatActionRow>)
    @Insert suspend fun insertUsage(rows: List<UsageRow>)

    @Query("SELECT * FROM backup_restore WHERE id = 1") suspend fun pendingRestore(): PendingBackupRestore?
    @Insert suspend fun insertRestore(row: PendingBackupRestore)
    @Query("DELETE FROM backup_restore WHERE id = 1") suspend fun finishRestore()
}

@Dao
interface DayDao {
    /** QR-01: the newest logged meal, to notice a phone clock that went back. */
    @Query("SELECT MAX(eaten_at) FROM food_entry WHERE status NOT IN ('proposed', 'pending_delete')")
    suspend fun latestLoggedEatenAt(): Long?

    @Query("""UPDATE food_entry SET status = :status, hc_record_id = :recordId, synced_at = :syncedAt,
        sync_error = :error, updated_at = :updatedAt WHERE id = :id AND hc_version = :version AND status = :expectedStatus""")
    suspend fun replaceSyncResult(
        id: String, version: Long, expectedStatus: String, status: String, recordId: String?,
        syncedAt: Long?, error: String?, updatedAt: Long,
    )

    @Query("SELECT * FROM food_entry WHERE date BETWEEN :first AND :last")
    fun observeRange(first: String, last: String): Flow<List<FoodEntry>>

    @Query("SELECT * FROM message WHERE chat_id = :chat ORDER BY rowid")
    fun observeMessages(chat: String): Flow<List<ChatMessage>>

    @Query("SELECT * FROM message WHERE chat_id = :chat ORDER BY rowid")
    suspend fun messages(chat: String): List<ChatMessage>

    @Query("SELECT * FROM message WHERE id = :id") suspend fun message(id: String): ChatMessage?
    /** NC-04: whether I sent or added something in this chat since then, or a card that came since is still open. */
    @Query("""SELECT EXISTS(SELECT 1 FROM message m WHERE m.chat_id = :chat AND m.created_at >= :since AND (
        (m.role = 'user' AND (m.text IS NOT NULL OR m.image_paths IS NOT NULL)) OR (m.proposal_resolution IS NULL AND (
            EXISTS(SELECT 1 FROM food_entry f WHERE f.proposal_message_id = m.id AND f.status = 'proposed') OR
            EXISTS(SELECT 1 FROM drink_entry d WHERE d.proposalMessageId = m.id AND d.status = 'proposed')))))""")
    suspend fun usedSince(chat: String, since: Long): Boolean
    /** NC-17: the newest card of a chat that was neither saved nor discarded. */
    @Query("""SELECT m.id FROM message m WHERE m.chat_id = :chat AND m.role = 'assistant' AND m.proposal_resolution IS NULL AND (
        EXISTS(SELECT 1 FROM food_entry f WHERE f.proposal_message_id = m.id AND f.status = 'proposed') OR
        EXISTS(SELECT 1 FROM drink_entry d WHERE d.proposalMessageId = m.id AND d.status = 'proposed'))
        ORDER BY m.rowid DESC LIMIT 1""")
    fun observeUnsavedCard(chat: String): Flow<String?>
    @Query("SELECT * FROM conversation ORDER BY last_used_at DESC, id") fun conversations(): Flow<List<Conversation>>
    @Query("SELECT * FROM conversation WHERE id = :id") suspend fun conversation(id: String): Conversation?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertConversation(row: Conversation)
    @Query("UPDATE conversation SET last_used_at = :at WHERE id = :id") suspend fun touchConversation(id: String, at: Long)
    @Query("UPDATE conversation SET title = :title, renamed = 1 WHERE id = :id") suspend fun rename(id: String, title: String): Int
    @Query("UPDATE conversation SET title = :title WHERE id = :id AND renamed = 0 AND title = 'New chat'")
    suspend fun titleConversation(id: String, title: String)
    @Query("UPDATE conversation SET title = :title WHERE id = :id AND renamed = 0")
    suspend fun autoTitle(id: String, title: String)
    @Query("""
        SELECT m.chat_id, m.id AS message_id, c.title, COALESCE(m.text, '') AS excerpt
          FROM message m JOIN conversation c ON m.chat_id = c.id
         WHERE instr(lower(m.text), lower(:query)) > 0
         ORDER BY m.created_at DESC LIMIT 100
    """)
    fun searchMessages(query: String): Flow<List<ChatSearchHit>>

    @Query("SELECT * FROM my_food ORDER BY id") fun observeFoods(): Flow<List<StoredFood>>
    @Query("SELECT * FROM my_food ORDER BY id") suspend fun foods(): List<StoredFood>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveFood(row: StoredFood)
    @Query("DELETE FROM my_food WHERE id = :id") suspend fun deleteFood(id: String)
    @Query("SELECT COUNT(*) FROM food_entry WHERE my_food_id = :foodId AND id != :entryId")
    suspend fun otherFoodLinks(foodId: String, entryId: String): Int
    @Query("UPDATE chat_action SET payload = :payload WHERE id = :id AND state = :state")
    suspend fun updateActionPayload(id: String, state: String, payload: String): Int

    @Query("SELECT a.* FROM chat_action a JOIN message m ON a.message_id = m.id WHERE m.chat_id = :chat ORDER BY m.rowid, a.id")
    fun observeActions(chat: String): Flow<List<ChatActionRow>>
    @Query("SELECT a.* FROM chat_action a JOIN message m ON a.message_id = m.id WHERE a.type IN ('meal_plan', 'plan_meal_request', 'plan_meal_response', 'plan_nudge') AND (a.type != 'plan_meal_request' OR a.state != 'pending' OR m.awaiting_reply = 1) ORDER BY m.created_at, a.id")
    suspend fun mealPlanActions(): List<ChatActionRow>
    @Query("SELECT a.* FROM chat_action a JOIN message m ON a.message_id = m.id WHERE a.type IN ('meal_plan', 'plan_meal_request', 'plan_meal_response', 'plan_nudge') AND (a.type != 'plan_meal_request' OR a.state != 'pending' OR m.awaiting_reply = 1) ORDER BY m.created_at, a.id")
    fun observeMealPlanActions(): Flow<List<ChatActionRow>>
    @Query("SELECT DISTINCT f.* FROM food_entry f JOIN chat_action a ON a.message_id = f.proposal_message_id JOIN message m ON m.id = a.message_id WHERE a.type = 'plan_meal_response' AND (f.status != 'proposed' OR m.proposal_resolution IS NULL)")
    suspend fun mealPlanEntries(): List<FoodEntry>
    @Query("SELECT DISTINCT f.* FROM food_entry f JOIN chat_action a ON a.message_id = f.proposal_message_id JOIN message m ON m.id = a.message_id WHERE a.type = 'plan_meal_response' AND (f.status != 'proposed' OR m.proposal_resolution IS NULL)")
    fun observeMealPlanEntries(): Flow<List<FoodEntry>>
    /** MP-65/66: the Meal plan tab's own links, derived from rows, never from a stored flag. */
    @Query("SELECT a.* FROM chat_action a JOIN message m ON a.message_id = m.id WHERE a.type = 'plan_slot_response' ORDER BY m.created_at, a.id")
    fun observeSlotLinks(): Flow<List<ChatActionRow>>
    @Query("SELECT a.* FROM chat_action a JOIN message m ON a.message_id = m.id WHERE a.type = 'plan_slot_response' AND a.payload = :key")
    suspend fun slotLinks(key: String): List<ChatActionRow>
    @Query("SELECT DISTINCT f.* FROM food_entry f JOIN chat_action a ON a.message_id = f.proposal_message_id JOIN message m ON m.id = a.message_id WHERE a.type = 'plan_slot_response' AND (f.status != 'proposed' OR m.proposal_resolution IS NULL)")
    fun observeSlotEntries(): Flow<List<FoodEntry>>
    @Query("SELECT DISTINCT f.* FROM food_entry f JOIN chat_action a ON a.message_id = f.proposal_message_id JOIN message m ON m.id = a.message_id WHERE a.type = 'plan_slot_response' AND a.payload = :key AND (f.status != 'proposed' OR m.proposal_resolution IS NULL)")
    suspend fun slotEntries(key: String): List<FoodEntry>
    @Query("DELETE FROM chat_action WHERE message_id = :message AND type = 'plan_meal_request'")
    suspend fun clearPlanMealRequest(message: String)
    @Query("DELETE FROM chat_action WHERE message_id = :message AND type = 'plan_nudge'")
    suspend fun clearPlanNudge(message: String)
    @Query("SELECT * FROM chat_action WHERE type = 'packaged_share' AND state IN ('consent', 'ready') ORDER BY rowid")
    suspend fun pendingPackagedShares(): List<ChatActionRow>
    @Query("UPDATE chat_action SET state = 'not_shared' WHERE type = 'packaged_share' AND state IN ('consent', 'ready', 'queued')")
    suspend fun cancelPackagedShares()
    /** LT-16: a new message of mine closes a search card that is still waiting, as Not now. */
    @Query("""UPDATE chat_action SET state = 'dismissed' WHERE type = 'web_search' AND state = 'ready'
        AND message_id IN (SELECT id FROM message WHERE chat_id = :chat)""")
    suspend fun dismissWaitingSearch(chat: String)
    @Query("SELECT * FROM chat_action WHERE message_id = :message") suspend fun actionsForMessage(message: String): List<ChatActionRow>
    @Query("SELECT * FROM chat_action WHERE id = :id") suspend fun action(id: String): ChatActionRow?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAction(row: ChatActionRow)
    @Insert suspend fun insertSlotLink(row: ChatActionRow)
    @Query("DELETE FROM chat_action WHERE message_id = :message AND type = 'stopped_reply'")
    suspend fun clearStoppedReply(message: String)
    /** CF-22: the card's opening amount and what it shows of it, replaced by each chip or edit. */
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveChosenAmount(row: ChatActionRow)
    /** DH-36: replaced when the food's amount or time changes while its drink is Off. */
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveHydrationOff(row: ChatActionRow)
    /** CF-22, CF-24b: what an unsaved card kept for itself leaves with it. */
    @Query("DELETE FROM chat_action WHERE message_id = :message AND type IN ('chosen_amount', 'hydration_off')")
    suspend fun clearCardState(message: String)
    @Query("DELETE FROM chat_action WHERE id IN (:ids)") suspend fun deleteActions(ids: List<String>)
    @Query("UPDATE chat_action SET state = :state WHERE id = :id AND state = :previous")
    suspend fun transitionAction(id: String, previous: String, state: String): Int

    @Query("SELECT * FROM food_entry WHERE date = :day ORDER BY eaten_at, rowid")
    fun observeEntries(day: String): Flow<List<FoodEntry>>

    @Query("""SELECT date AS foodDay, eaten_at AS eatenAt, eaten_at_offset AS offsetSeconds,
        my_food_id AS savedFoodId, quantity AS amount, unit FROM food_entry
        WHERE date BETWEEN :first AND :last AND status IN ('confirmed', 'synced', 'sync_failed')""")
    fun observeStarterHistory(first: String, last: String): Flow<List<com.piyushdoorwar.ahaarly.core.chat.StarterHistory>>

    @Query("""SELECT DISTINCT m.id, m.chat_id FROM message m JOIN food_entry f ON f.proposal_message_id = m.id
        JOIN conversation c ON c.id = m.chat_id WHERE f.date = :day""")
    fun observeLogOrigins(day: String): Flow<List<LogOrigin>>

    /** LK-60: for each proposal logged on the day, the photos of the user message just before it. */
    @Query("""SELECT p.id AS proposal_id, (SELECT u.image_paths FROM message u WHERE u.chat_id = p.chat_id
        AND u.role = 'user' AND u.created_at <= p.created_at AND u.id != p.id ORDER BY u.created_at DESC, u.rowid DESC LIMIT 1) AS image_paths
        FROM message p WHERE p.id IN (SELECT proposal_message_id FROM food_entry WHERE date = :day)""")
    fun observeLogPhotos(day: String): Flow<List<LogPhoto>>

    @Query("SELECT * FROM food_entry WHERE date = :day ORDER BY rowid")
    suspend fun entries(day: String): List<FoodEntry>

    /** HC-20: entries on any day that are not (or no longer) in Health Connect. */
    @Query("SELECT * FROM food_entry WHERE status IN (" + NutritionRetrySelection.SQL_STATUSES + ") ORDER BY date, rowid")
    fun observeUnsynced(): Flow<List<FoodEntry>>

    /** ST-29: the foods the erase page counts. */
    @Query("SELECT COUNT(*) FROM food_entry WHERE status IN ('confirmed', 'sync_failed', 'synced')")
    suspend fun loggedCount(): Int

    @Query("SELECT f.* FROM food_entry f JOIN message m ON f.proposal_message_id = m.id WHERE m.chat_id = :chat ORDER BY f.rowid")
    fun observeChatEntries(chat: String): Flow<List<FoodEntry>>
    @Query("SELECT * FROM food_entry WHERE proposal_message_id = :message ORDER BY rowid")
    suspend fun proposalEntries(message: String): List<FoodEntry>
    @Query("SELECT * FROM food_entry WHERE id = :id") suspend fun entry(id: String): FoodEntry?
    @Query("SELECT * FROM food_entry WHERE id IN (:ids)") fun observeEditTargets(ids: List<String>): Flow<List<FoodEntry>>
    @Query("SELECT name, count(*) AS count FROM food_entry WHERE status IN ('confirmed', 'synced', 'sync_failed') GROUP BY name")
    suspend fun loggedFoodNames(): List<LoggedFoodName>
    @Query("DELETE FROM food_entry WHERE id = :id AND status = 'pending_delete'") suspend fun finishDelete(id: String)

    @Insert suspend fun insert(message: ChatMessage)
    @Query("UPDATE message SET api_content = :content WHERE id = :id AND chat_id = :chat AND awaiting_reply = 1")
    suspend fun updatePendingContent(id: String, chat: String, content: String): Int
    @Query("UPDATE message SET proposal_resolution = :reason WHERE id = :id AND proposal_resolution IS NULL")
    suspend fun resolveProposal(id: String, reason: String)
    @Query("UPDATE message SET reply_failure = :reason WHERE id = :id AND awaiting_reply = 1")
    suspend fun failReply(id: String, reason: String)

    @Query("DELETE FROM message WHERE id = :id AND chat_id = :chat AND awaiting_reply = 1")
    suspend fun deleteUnanswered(chat: String, id: String): Int
    @Insert suspend fun insertEntries(entries: List<FoodEntry>)
    @Insert suspend fun insertUsage(row: UsageRow)
    @Update suspend fun updateEntries(entries: List<FoodEntry>)

    @Query("DELETE FROM food_entry WHERE id = :id AND status = 'proposed'")
    suspend fun removeProposalItem(id: String)

    @Query("DELETE FROM food_entry WHERE proposal_message_id = :messageId AND status = 'proposed'")
    suspend fun discardProposal(messageId: String)

    /** LK-102: food rows from this chat that are more than a proposal keep the chat. */
    @Query("""SELECT COUNT(*) FROM food_entry WHERE status != 'proposed'
        AND proposal_message_id IN (SELECT id FROM message WHERE chat_id = :chat)""")
    suspend fun keptFoodInChat(chat: String): Int

    @Query("SELECT image_paths FROM message WHERE chat_id = :chat AND image_paths IS NOT NULL")
    suspend fun chatPhotoPaths(chat: String): List<String>

    @Query("SELECT COUNT(*) FROM message WHERE image_paths LIKE '%' || :path || '%'")
    suspend fun photoReferences(path: String): Int

    @Query("""DELETE FROM food_entry WHERE status = 'proposed'
        AND proposal_message_id IN (SELECT id FROM message WHERE chat_id = :chat)""")
    suspend fun deleteChatProposals(chat: String)

    @Query("DELETE FROM chat_action WHERE message_id IN (SELECT id FROM message WHERE chat_id = :chat)")
    suspend fun deleteChatActions(chat: String)

    @Query("DELETE FROM message WHERE chat_id = :chat")
    suspend fun deleteChatMessages(chat: String)

    @Query("DELETE FROM conversation WHERE id = :chat")
    suspend fun deleteConversation(chat: String)

    /** MF-21: saved foods by when they were last eaten. */
    @Query("""SELECT my_food_id FROM food_entry WHERE my_food_id IS NOT NULL AND eaten_at >= :since
        AND status IN ('confirmed', 'sync_failed', 'synced') GROUP BY my_food_id ORDER BY MAX(eaten_at) DESC""")
    fun observeLastLoggedFoods(since: Long): Flow<List<String>>

    /** CF-21: how much of a saved food I had last time, on any day, waiting to sync or not. */
    @Query("""SELECT quantity, unit FROM food_entry WHERE my_food_id = :foodId
        AND status IN ('confirmed', 'sync_failed', 'synced') ORDER BY eaten_at DESC, created_at DESC, rowid DESC LIMIT 1""")
    suspend fun lastLoggedAmount(foodId: String): com.piyushdoorwar.ahaarly.core.chat.LoggedAmount?

    @Query("SELECT * FROM usage_log ORDER BY created_at DESC, id DESC")
    fun observeUsage(): Flow<List<UsageRow>>

    @Query("UPDATE usage_log SET credits_micro = :creditsMicro WHERE request_id = :requestId AND (credits_micro IS NULL OR credits_micro != :creditsMicro)")
    suspend fun updateUsageCredits(requestId: String, creditsMicro: Long): Int

    /** QR-14: usage rows are bookkeeping; food, drinks, chats and saved foods are never removed by age. */
    @Query("DELETE FROM usage_log WHERE created_at < :before")
    suspend fun deleteUsageBefore(before: Long): Int

    @Query("DELETE FROM usage_log")
    suspend fun clearUsage()
}

data class LogOrigin(val id: String, val chat_id: String)

data class LogPhoto(val proposal_id: String, val image_paths: String?)

@Database(entities = [DrinkEntry::class, ChatMessage::class, FoodEntry::class, UsageRow::class, Conversation::class,
    StoredFood::class, ChatActionRow::class, PendingBackupRestore::class,
    SyncChange::class, SyncClock::class, SyncSetting::class, MyFoodCatalogReceipt::class], version = 14)
abstract class AhaarlyDatabase : RoomDatabase() {
    abstract fun dayDao(): DayDao
    abstract fun drinkDao(): DrinkDao
    abstract fun backupDao(): BackupDao
    internal abstract fun syncOutbox(): SyncOutboxDao
    internal abstract fun myFoodCatalog(): MyFoodCatalogDao
}
