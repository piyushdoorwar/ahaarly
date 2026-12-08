package com.piyushdoorwar.ahaarly.data.db

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.util.UUID
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class MyFoodRepository(private val database: AhaarlyDatabase) {
    private val dao = database.dayDao()
    val foods = dao.observeFoods().map { it.map(StoredFood::reference) }

    suspend fun snapshot() = dao.foods().map(StoredFood::reference)

    /** BK-20, BK-21: foods marked Needs review stay out of chat context and matching until fixed. */
    suspend fun usable() = snapshot().filter { it.food.issues().isEmpty() }

    suspend fun findByBarcode(code: String) = snapshot().firstOrNull { it.food.barcode == code }

    suspend fun save(food: MyFood, id: String? = null) = database.withTransaction {
        require(food.issues().isEmpty())
        val existing = food.barcode?.let { findByBarcode(it) }
        require(existing == null || existing.id == id) { "This barcode is already in My Foods." }
        dao.saveFood(StoredFood(id ?: UUID.randomUUID().toString(), Json.encodeToString(food), System.currentTimeMillis()))
    }

    suspend fun delete(id: String) = dao.deleteFood(id)
}

private fun StoredFood.reference() = FoodReference(id, Json.decodeFromString<MyFood>(data))

fun FoodEntry.asMyFood() = MyFood(name, brand, product_size, portion = quantity, unit = unit, nutrients = foodItem().allValues())
