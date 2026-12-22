package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.barcode.SaveFromChat
import com.piyushdoorwar.ahaarly.core.barcode.asUpdateOf
import com.piyushdoorwar.ahaarly.core.model.MyFood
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

/** PK-09 with DH-39 and SK-18: updating from a label capture keeps what only the saved food has. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class UpdateSavedFoodTest {
    private lateinit var db: AhaarlyDatabase

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
    }

    @After fun close() { db.close() }

    private val capture = PackagedSave.fromLabel(ProposalLabel(name = "Invented puffs", brand = "Example Snacks",
        pack_size = "60 g", serving_size = "30 g", basis = "g", per_100 = listOf("kcal" to 400.0, "protein_g" to 8.0,
            "carbs_g" to 70.0, "fat_g" to 10.0).map { LabelNutrient(it.first, it.second) }), null)

    private fun saved(counts: Boolean?) = capture.food.copy(aliases = listOf("puffs", "evening snack"),
        counts_in_hydration = counts, ingredients = "Rice, salt", barcode = "08901234567890",
        nutrients = capture.food.nutrients + ("kcal" to 200.0))

    private fun assertKept(before: MyFood, after: MyFood) {
        assertEquals(before.aliases, after.aliases)
        assertEquals(before.counts_in_hydration, after.counts_in_hydration)
        assertEquals(before.ingredients, after.ingredients)
        assertEquals(before.barcode, after.barcode)
        assertEquals(120.0, after.nutrients.getValue("kcal"), 1e-9)
    }

    @Test fun `PK-09 DH-39 the receipt comparison keeps aliases, hydration, ingredients and barcode`() {
        for (counts in listOf(true, false, null)) assertKept(saved(counts), capture.food.asUpdateOf(saved(counts)))
    }

    @Test fun `PK-09 DH-39 ingredients the label read replace the saved ones`() {
        val read = capture.food.copy(ingredients = "Corn")
        assertEquals("Corn", read.asUpdateOf(saved(true)).ingredients)
    }

    @Test fun `MF-18 DH-39 saving the gap editor comparison keeps them, even for a logged drink`() = runBlocking {
        val dao = db.dayDao()
        val repo = PackagedSaveRepository(db)
        val foods = MyFoodRepository(db)
        for ((n, counts) in listOf(false, null).withIndex()) {
            val id = "00000000-0000-4000-8000-00000000000$n"
            val row = FoodEntry(id = id, date = "2026-12-20", eaten_at = 1, eaten_at_offset = 0, meal_type = "snack",
                name = "Invented puffs", brand = null, quantity = 30.0, unit = "g", kcal = 120.0, protein_g = 2.4,
                carbs_g = 21.0, fat_g = 3.0, fiber_g = null, nutrients = "{}", confidence = "high", note = null,
                proposal_message_id = "m$n", created_at = 1, updated_at = 1, status = "synced")
            dao.insert(ChatMessage("m$n", row.date, "assistant", "x", api_content = "[]", created_at = 1, chat_id = "c"))
            dao.insertEntries(listOf(row))
            dao.insertAction(packagedSaveAction(id, "m$n", capture))
            db.drinkDao().insert(DrinkEntry("d$n", row.date, 1, 0, "Invented puffs", false, 200.0, id, "m$n", "synced"))
            foods.save(saved(counts), "food")
            assertEquals(RequestedSave.DIFFERENT, repo.saveRequested(id, capture.food))
            val offer = repo.offer(id)
            assertEquals(SaveFromChat.UPDATE_SAVED, offer.route)
            assertEquals(SavedFoodEditResult.COMMITTED,
                foods.editFromCard(requireNotNull(offer.existing), requireNotNull(offer.food)))
            assertKept(saved(counts), foods.snapshot().single().food)
            foods.delete("food")
        }
    }
}
