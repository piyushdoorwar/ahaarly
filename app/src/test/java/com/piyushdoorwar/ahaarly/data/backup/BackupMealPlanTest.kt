package com.piyushdoorwar.ahaarly.data.backup

import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan
import com.piyushdoorwar.ahaarly.core.plan.PlannerMessage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupMealPlanTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun MP_68_the_fixed_plan_and_its_chat_round_trip_through_the_backup_preferences() {
        val plan = FixedMealPlan(
            mapOf("lunch" to PlannedMeal("lunch", "Dal and roti", listOf(
                PlannedItem("Dal", "1 bowl", 210.0, 11.0, 27.0, 7.0, 7.0, emptyList(), emptyList())))),
            listOf(PlannerMessage("user", "Plan my day")))
        val restored = json.decodeFromString<BackupPreferences>(json.encodeToString(BackupPreferences(mealPlan = plan)))
        assertEquals(plan, restored.mealPlan)
    }

    @Test fun MP_68_an_older_backup_without_a_plan_decodes_with_none() {
        assertNull(json.decodeFromString<BackupPreferences>("""{"effort":"medium","photo_retention_days":30}""").mealPlan)
    }
}
