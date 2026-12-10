package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.RecordIds
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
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
        dao.saveFood(StoredFood(id ?: RecordIds.new(), Json.encodeToString(food), System.currentTimeMillis()))
    }

    suspend fun delete(id: String) = dao.deleteFood(id)

    suspend fun editFromCard(ref: FoodReference, edited: MyFood): Boolean = database.withTransaction {
        if (snapshot().firstOrNull { it.id == ref.id }?.food != ref.food) return@withTransaction false
        save(edited, ref.id)
        true
    }

    /** SC-19: attach only to the same current record; never replace nutrition with catalog data. */
    suspend fun attachBarcode(ref: FoodReference, code: String): Boolean = database.withTransaction {
        val current = snapshot().firstOrNull { it.id == ref.id } ?: return@withTransaction false
        if (current.food != ref.food || current.food.barcode != null ||
            com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode(code) != code ||
            findByBarcode(code) != null) return@withTransaction false
        save(current.food.copy(barcode = code), current.id)
        true
    }

    suspend fun saveEquivalent(ref: FoodReference, edited: MyFood, measure: ServingMeasure): Boolean = database.withTransaction {
        val current = snapshot().firstOrNull { it.id == ref.id } ?: return@withTransaction false
        if (current.food != ref.food) return@withTransaction false
        val revised = current.food.copy(equivalent_amount = edited.equivalent_amount, equivalent_unit = edited.equivalent_unit)
        if (!revised.supportsEquivalent(measure)) return@withTransaction false
        save(revised, ref.id)
        true
    }
}

private fun StoredFood.reference() = FoodReference(id, Json.decodeFromString<MyFood>(data))

fun FoodEntry.asMyFood() = MyFood(name, brand, product_size, portion = quantity, unit = unit, nutrients = foodItem().allValues())
