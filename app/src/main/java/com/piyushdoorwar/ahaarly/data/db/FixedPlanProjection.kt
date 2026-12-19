package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.plan.MealSlots
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** MP-66: each chosen slot's state today, from the linked rows (shared by the tab and the dashboard). */
internal fun fixedPlanStates(dao: DayDao, settings: Flow<Settings>): Flow<Map<String, PlanMealState>> =
    combine(dao.observeSlotLinks(), dao.observeSlotEntries(), settings) { links, entries, current ->
        val today = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault()).toString()
        MealSlots.chosen(current.aboutMe.foodPreferences.mealSlots).associateWith { slotState(it, today, links, entries) }
    }
