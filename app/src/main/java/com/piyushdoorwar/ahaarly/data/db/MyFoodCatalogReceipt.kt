package com.piyushdoorwar.ahaarly.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

/** SC-12b: device-local product-only delivery receipt, never exported or Drive-synced. */
@Entity(tableName = "my_food_catalog_receipt")
internal data class MyFoodCatalogReceipt(
    @PrimaryKey val foodId: String,
    val operationId: String,
    val owner: String,
    val document: String,
    val createdAt: Long,
    val state: String = "pending",
) {
    fun draft(): CatalogDraftSubmission? = runCatching { Json.decodeFromString<CatalogDraftSubmission>(document) }.getOrNull()
}

@Dao
internal interface MyFoodCatalogDao {
    @Query("SELECT * FROM my_food_catalog_receipt")
    fun observe(): Flow<List<MyFoodCatalogReceipt>>

    @Query("SELECT * FROM my_food_catalog_receipt WHERE foodId = :foodId")
    suspend fun get(foodId: String): MyFoodCatalogReceipt?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(receipt: MyFoodCatalogReceipt)

    @Query("UPDATE my_food_catalog_receipt SET state = :state WHERE foodId = :foodId AND operationId = :operationId AND state = 'pending'")
    suspend fun finish(foodId: String, operationId: String, state: String): Int

    @Query("DELETE FROM my_food_catalog_receipt WHERE foodId = :foodId")
    suspend fun delete(foodId: String)

    @Query("UPDATE my_food_catalog_receipt SET state = 'not_shared' WHERE state = 'pending'")
    suspend fun cancelPending()

    @Query("DELETE FROM my_food_catalog_receipt")
    suspend fun clear()
}
