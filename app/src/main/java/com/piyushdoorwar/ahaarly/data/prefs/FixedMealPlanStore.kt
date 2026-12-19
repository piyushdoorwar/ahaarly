package com.piyushdoorwar.ahaarly.data.prefs

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.fixedMealPlanStore by preferencesDataStore(
    name = "fixed_meal_plan",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** MP-60/62: one plan and its small chat, on the device only (never logged, never in telemetry). */
internal class FixedMealPlanStore(private val context: Context) {
    private val key = stringPreferencesKey("plan")
    private val json = Json { ignoreUnknownKeys = true }

    val plan: Flow<FixedMealPlan> = context.fixedMealPlanStore.data.map { decode(it[key]) }

    suspend fun current(): FixedMealPlan = plan.first()

    suspend fun update(change: (FixedMealPlan) -> FixedMealPlan) {
        context.fixedMealPlanStore.edit { it[key] = json.encodeToString(change(decode(it[key]))) }
    }

    suspend fun clearAll() { context.fixedMealPlanStore.edit { it.clear() } }

    private fun decode(raw: String?): FixedMealPlan =
        raw?.let { runCatching { json.decodeFromString<FixedMealPlan>(it) }.getOrNull() } ?: FixedMealPlan()
}
