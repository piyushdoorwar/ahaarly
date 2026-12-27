package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.health.connect.client.records.NutritionRecord
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** CF-15: one meal for every new row of an unsaved proposal, all or none. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class WholeCardMealTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
    private val dao = db.dayDao()
    private val drinks = DrinkRepository(db, Silent, MutableStateFlow(Settings(photoDays = 7)))

    @After fun close() = db.close()

    private fun row(id: String, snapshot: String? = null) = FoodEntry(id, "2026-12-10", 1, 0, "snack", "Invented $id", null,
        1.0, "bowl", 100.0, 5.0, 11.0, 4.0, null, "{}", "high", null, proposal_message_id = "card", status = "proposed",
        created_at = 1, updated_at = 1).copy(edit_snapshot = snapshot)

    private suspend fun card() = dao.insert(ChatMessage("card", "2026-12-10", "assistant", "Estimate",
        api_content = "[]", created_at = 1, chat_id = "chat"))

    @Test fun `CF-15 every new row changes, times and values stay, and edit rows are left alone`() = runBlocking {
        dao.insertConversation(Conversation("chat", null, 1, 1, "Invented"))
        card()
        val rows = listOf(row("dal"), row("rice"), row("edit", snapshot = "{}"))
        dao.insertEntries(rows)
        drinks.changeProposalMeal(rows, "lunch", 9)
        assertEquals(rows.take(2).map { it.copy(meal_type = "lunch", updated_at = 9) }, listOf("dal", "rice").map { dao.entry(it) })
        assertEquals(rows.last(), dao.entry("edit"))
    }

    @Test fun `CF-15 one row that changed meanwhile leaves the whole card as it was`() = runBlocking {
        dao.insertConversation(Conversation("chat", null, 1, 1, "Invented"))
        card()
        val rows = listOf(row("dal"), row("rice"))
        dao.insertEntries(listOf(rows[0], rows[1].copy(quantity = 2.0)))
        try { drinks.changeProposalMeal(rows, "lunch", 9); fail("A stale row must stop the change") }
        catch (_: StaleProposalEdit) { }
        assertEquals(rows[0], dao.entry("dal"))
        assertEquals("snack", dao.entry("rice")?.meal_type)
    }

    private object Silent : HealthSyncGateway {
        override val writePermission = "nutrition-write"
        override val readPermission = "nutrition-read"
        override val hydrationWritePermission = "hydration-write"
        override val ownPackageName = "com.example.fixture"
        override fun availability() = HealthConnectGateway.Availability.AVAILABLE
        override suspend fun grantedPermissions() = emptySet<String>()
        override suspend fun hasWritePermission() = false
        override suspend fun write(items: List<FoodItem>): List<String> = error("CF-11: nothing is written before the review")
        override suspend fun delete(clientId: String) = error("CF-11")
        override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> = emptyList()
        override suspend fun writeDrink(drink: DrinkEntry) = error("CF-11")
        override suspend fun deleteDrink(id: String) = error("CF-11")
    }
}
