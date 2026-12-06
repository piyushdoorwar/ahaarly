package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.util.UUID
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class MyFoodRepository(private val dao: DayDao) {
    val foods = dao.observeFoods().map { it.map(StoredFood::reference) }

    suspend fun snapshot() = dao.foods().map(StoredFood::reference)

    suspend fun save(food: MyFood, id: String? = null) {
        require(food.issues().isEmpty())
        dao.saveFood(StoredFood(id ?: UUID.randomUUID().toString(), Json.encodeToString(food), System.currentTimeMillis()))
    }

    suspend fun delete(id: String) = dao.deleteFood(id)
}

private fun StoredFood.reference() = FoodReference(id, Json.decodeFromString<MyFood>(data))

fun FoodEntry.asMyFood() = MyFood(name, brand, product_size, portion = quantity, unit = unit, nutrients = foodItem().allValues())
