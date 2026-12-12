package com.piyushdoorwar.ahaarly.data.backup

import com.piyushdoorwar.ahaarly.core.chat.MealPlan
import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.chat.weekDigest
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.data.db.*
import com.piyushdoorwar.ahaarly.data.drive.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MealPlanBackupTest {
    @get:Rule val temporary = TemporaryFolder()
    private val date = LocalDate.parse("2026-12-12")
    private val day = date.toString()
    private val targets = DailyTargets(calories = 2100, protein = 110)
    private val item = PlannedItem("Dal", "1 bowl", 500.0, 20.0, 60.0, 12.0, 8.0, emptyList(), emptyList())
    private val meals = listOf(PlannedMeal("lunch", "Dal bowl", listOf(item)),
        PlannedMeal("dinner", "Dal and rice", listOf(item)))
    private val digest = weekDigest(date, emptyList(), { targets }, false)
    private val plan = MealPlan(day, "full_day", meals, "")
    private val link = PlanMealLink("active", 0)
    private val pendingLink = PlanMealLink("active", 1)

    private fun fixture(): BackupSnapshot {
        val active = storedPlanAction("active", "chat", 2, plan, targets, digest)
        val original = storedPlanAction("old", "chat", 1, plan, targets, digest)
        val old = original.copy(state = "replaced",
            payload = Json.encodeToString(requireNotNull(original.storedMealPlan()).copy(replacedBy = active.id)))
        val actions = listOf(old, active, planMealRequest("request", link).copy(state = "answered"),
            planMealResponse("answer", link), planMealRequest("pending", pendingLink), planNudgeAction("request", day, true))
        val messages = actions.map { it.message_id }.distinct().mapIndexed { i, id ->
            val user = id in setOf("request", "pending")
            ChatMessage(id, day, if (user) "user" else "assistant", null, api_content = "[]",
                created_at = i.toLong() + 1, chat_id = "chat", awaiting_reply = id == "pending")
        }
        val food = FoodEntry(id = "food", date = day, eaten_at = 1, eaten_at_offset = 0,
            meal_type = "lunch", name = "Dal", brand = null, quantity = 1.0, unit = "bowl",
            kcal = 500.0, protein_g = 20.0, carbs_g = 60.0, fat_g = 12.0, fiber_g = 8.0, nutrients = "{}",
            confidence = "medium", note = null, proposal_message_id = "answer", status = "confirmed",
            created_at = 1, updated_at = 1)
        return BackupSnapshot(listOf(food), listOf(Conversation("chat", day, 1, 2, "Lunch")),
            messages, emptyList(), actions, emptyList(),
            BackupProfile("Fixture", AboutMe(foodPreferences = FoodPreferences(diet = "vegetarian",
                allergies = setOf("peanuts"), avoidedFoods = listOf("Okra")))),
            BackupPreferences(mealPlanSuggestion = false), emptyMap())
    }

    private fun verifyRestored(restored: BackupSnapshot) {
        val projection = MealPlanProjection(restored.actions, restored.entries)
        assertEquals("active", projection.active(day)?.id)
        assertEquals("active", projection.plans.single { it.id == "old" }.replacedBy)
        assertEquals(PlanMealState.LOGGED, projection.state(link))
        assertEquals(PlanMealState.PENDING, projection.state(pendingLink))
        assertTrue(projection.planningStarted(day))
        assertEquals(PlanMealState.AVAILABLE, projection.copy(entries = emptyList()).state(link))
        assertEquals(setOf("peanuts"), restored.profile.about_me.foodPreferences.allergies)
        assertEquals("vegetarian", restored.profile.about_me.foodPreferences.diet)
        assertEquals(listOf("Okra"), restored.profile.about_me.foodPreferences.avoidedFoods)
        assertFalse(restored.settings.mealPlanSuggestion)
    }

    @Test fun MP_50_BK_05a_manual_backup_preserves_plan_and_meal_links_and_preferences() {
        val original = fixture()
        val bytes = ByteArrayOutputStream().also { BackupCodec.write(it, original, "2026-12-12T00:00:00Z", "test") }.toByteArray()
        val restored = BackupCodec.read(bytes.inputStream(), temporary.newFolder())
        assertEquals(original, restored)
        verifyRestored(restored)
    }

    private inline fun <reified T> wire(value: T): JsonObject = syncJson.encodeToJsonElement(value).jsonObject

    @Test fun MP_50_DS_17a_incremental_restore_preserves_plan_state_and_delete_replay() {
        val original = fixture()
        val device = "d165bcef-9f14-4b86-93e4-14194aa8c95c"
        val rows = buildList {
            original.conversations.forEach { add(SyncRow("conversation", it.id, 10, wire(it))) }
            original.messages.forEach { add(SyncRow("message", it.id, 10, wire(it))) }
            original.actions.forEach { add(SyncRow("chat_action", it.id, 10, wire(it))) }
            original.entries.forEach { add(SyncRow("food_entry", it.id, 10, foodSyncRow(it))) }
            add(SyncRow("settings", "profile", 10, buildJsonObject { put("profile", wire(original.profile)) }))
            add(SyncRow("settings", "preferences", 10, wire(original.settings)))
        }
        val base = SyncSnapshot(device, 0, 10, rows)
        val head = SyncHead(device, 0, 0, 10, "Phone", "test", "2026-12-12T00:00:00Z")
        val restored = decodeSyncLibrary(rebuildSyncRows(base, emptyList(), head), emptyMap())
        verifyRestored(restored)
        val deleted = SyncSegment(device, 1, 11, listOf(SyncRow("food_entry", "food", 11)))
        val latest = decodeSyncLibrary(rebuildSyncRows(base, listOf(deleted), head.copy(segment = 1, through = 11)), emptyMap())
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(latest.actions, latest.entries).state(link))
        assertEquals(PlanMealState.PENDING, MealPlanProjection(latest.actions, latest.entries).state(pendingLink))
    }
}
