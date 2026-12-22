package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.barcode.SaveFromChat
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.proposal.LabelNutrient
import com.piyushdoorwar.ahaarly.core.proposal.ProposalLabel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** MF-18: the gap editor is built from the stored capture; the repository has no Claude client at all. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class SaveFromChatTest {
    private lateinit var db: AhaarlyDatabase
    private lateinit var dao: DayDao
    private lateinit var repo: PackagedSaveRepository
    private lateinit var foods: MyFoodRepository

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
        dao = db.dayDao()
        repo = PackagedSaveRepository(db)
        foods = MyFoodRepository(db)
    }

    @After fun close() { db.close() }

    private val label = ProposalLabel(name = "Invented puffs", basis = "g", serving_size = "30 g",
        per_100 = listOf(LabelNutrient("kcal", 400.0), LabelNutrient("protein_g", 8.0),
            LabelNutrient("carbs_g", 70.0), LabelNutrient("fat_g", 10.0)))
    private val incomplete = PackagedSave.fromLabel(label, null)

    private suspend fun entry(capture: PackagedSave? = incomplete, status: String = "synced"): FoodEntry {
        val row = FoodEntry(id = "00000000-0000-4000-8000-000000000001", date = "2026-12-20", eaten_at = 1,
            eaten_at_offset = 0, meal_type = "snack", name = "Invented puffs", brand = null, quantity = 30.0,
            unit = "g", kcal = 120.0, protein_g = 2.4, carbs_g = 21.0, fat_g = 3.0, fiber_g = null,
            nutrients = "{}", confidence = "high", note = null, proposal_message_id = "message",
            created_at = 1, updated_at = 1, status = status)
        dao.insert(ChatMessage("message", row.date, "assistant", "Review", api_content = "[]", created_at = 1, chat_id = "chat"))
        dao.insertEntries(listOf(row))
        capture?.let { dao.insertAction(packagedSaveAction(row.id, "message", it)) }
        return row
    }

    private fun filled(food: MyFood) = food.copy(brand = "Example Snacks", size = "60 g")

    @Test fun `MF-18 an incomplete label opens the gap editor prefilled from what the chat read`() = runBlocking {
        val row = entry()
        val offer = repo.offer(row.id)
        assertEquals(SaveFromChat.GAP_EDITOR, offer.route)
        assertEquals("Invented puffs", offer.food?.name)
        assertEquals(30.0, offer.food?.equivalent_amount)
        assertEquals(120.0, offer.food?.nutrients?.get("kcal"))
        assertNull(offer.food?.brand)
        assertEquals(MyFoodSource.LABEL_PHOTO, offer.food?.source)
    }

    @Test fun `MF-18 an entry with no label capture still opens the My Foods session`() = runBlocking {
        assertEquals(SaveFromChat.ASSISTANT, repo.offer(entry(capture = null).id).route)
    }

    @Test fun `MF-18 catalog and web captures are not label reads`() = runBlocking {
        val row = entry(incomplete.copy(labelReader = "catalog"))
        assertEquals(SaveFromChat.ASSISTANT, repo.offer(row.id).route)
        assertEquals(SaveFromChat.ASSISTANT, com.piyushdoorwar.ahaarly.core.barcode.saveFromChatRoute(
            incomplete.copy(labelReader = "web"), "ready", false, emptyList()))
    }

    @Test fun `MF-18 PK-10 saving the filled gaps saves once, links the entry and marks the request done`() = runBlocking {
        val row = entry()
        dao.insertAction(ChatActionRow("ask", "message", "save_food", "{}", "ready"))
        val food = requireNotNull(repo.offer(row.id).food)
        assertEquals(RequestedSave.REJECTED, repo.saveRequested(row.id, food, "ask"))
        assertEquals("ready", dao.action("ask")?.state)
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, filled(food), "ask"))
        val saved = foods.snapshot().single()
        assertEquals(saved.id, dao.entry(row.id)?.my_food_id)
        assertEquals(120.0, dao.entry(row.id)?.kcal)
        assertEquals("confirmed", dao.action("ask")?.state)
        assertEquals(SaveFromChat.ALREADY_SAVED, repo.offer(row.id).route)
        assertEquals(RequestedSave.REJECTED, repo.saveRequested(row.id, filled(food)))
        assertEquals(1, foods.snapshot().size)
    }

    @Test fun `MF-18 Do not save and Undo do not block a later explicit save`() = runBlocking {
        val row = entry()
        repo.skip(row.id)
        val food = filled(requireNotNull(repo.offer(row.id).food))
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, food))
        repo.undo(row.id)
        assertTrue(foods.snapshot().isEmpty())
        assertEquals(SaveFromChat.GAP_EDITOR, repo.offer(row.id).route)
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, food))
    }

    @Test fun `MF-18 PK-09 a different saved food is kept and offered for comparison`() = runBlocking {
        val row = entry()
        val food = filled(requireNotNull(repo.offer(row.id).food))
        foods.save(food.copy(nutrients = food.nutrients + ("kcal" to 200.0)), "existing")
        assertEquals(RequestedSave.DIFFERENT, repo.saveRequested(row.id, food))
        assertEquals(200.0, foods.snapshot().single().food.nutrients["kcal"])
        val offer = repo.offer(row.id)
        assertEquals(SaveFromChat.UPDATE_SAVED, offer.route)
        assertEquals("existing", offer.existing?.id)
    }

    @Test fun `MF-18 an unconfirmed proposal the chat asks to save is saved from its capture`() = runBlocking {
        val row = entry(status = "proposed")
        val food = filled(requireNotNull(repo.offer(row.id).food))
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, food))
        assertEquals("proposed", dao.entry(row.id)?.status)
        assertEquals(foods.snapshot().single().id, dao.entry(row.id)?.my_food_id)
    }
}
