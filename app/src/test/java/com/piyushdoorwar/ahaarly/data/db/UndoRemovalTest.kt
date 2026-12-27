package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.health.connect.client.records.NutritionRecord
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** FL-19, DH-51, MF-22: Undo is a delay before the Health Connect removal, never a second write (CF-11). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class UndoRemovalTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
    private val dao = db.dayDao()
    private val settings = MutableStateFlow(Settings(photoDays = 7, hydrationSync = true))
    private val health = Recorder()
    private val drinks = DrinkRepository(db, health, settings)
    private val sync = EntrySyncRepository(dao, health, settings, drinks)
    private val day = LocalDate.parse("2026-12-10")

    @After fun close() = db.close()

    private suspend fun logged(status: String = "synced"): FoodEntry {
        val food = FoodEntry("food", day.toString(), 1, 0, "lunch", "Invented dal", null, 100.0, "g", 100.0, 5.0, 11.0, 4.0, null, "{}",
            "high", null, proposal_message_id = null, status = status, hc_record_id = "hc", hc_version = 3,
            sync_error = "earlier".takeIf { status == "sync_failed" }, created_at = 1, updated_at = 2)
        dao.insertEntries(listOf(food))
        return food
    }
    private suspend fun drink(synced: Boolean, food: String? = null) =
        DrinkEntry("drink", day.toString(), 1, 0, "Water", true, 250.0, foodEntryId = food, status = if (synced) DRINK_SYNCED else DRINK_LOCAL,
            syncVersion = 4, mayBeSynced = synced).also { db.drinkDao().insert(it) }

    @Test fun `FL-19 Undo restores the entry, its drink, version and sync state with no Health Connect call`() = runBlocking {
        for (status in listOf("synced", "sync_failed")) for (syncedDrink in listOf(true, false)) {
            val food = logged(status)
            val drink = drink(syncedDrink, food.id)
            val removed = requireNotNull(sync.removeLocally(food, drink))
            assertEquals("pending_delete", dao.entry(food.id)?.status)
            assertTrue(db.drinkDao().loggedIds().isEmpty())
            assertTrue(sync.undoRemoval(removed))
            assertEquals(food, dao.entry(food.id))
            assertEquals(drink, db.drinkDao().entry(drink.id))
            // Undone, so a late end of the same wait sends nothing.
            sync.finishRemoval(removed)
            assertEquals(food, dao.entry(food.id))
            assertEquals(emptyList<String>(), health.calls)
            db.backupDao().clearEntries(); db.drinkDao().clear()
        }
    }

    @Test fun `FL-19 Health Connect hears of it only after the wait`() = runBlocking {
        val food = logged()
        val drink = drink(synced = true, food.id)
        val removed = requireNotNull(sync.removeLocally(food, drink))
        assertEquals(emptyList<String>(), health.calls)
        assertNull(sync.finishRemoval(removed))
        assertEquals(setOf("delete food", "deleteDrink drink"), health.calls.toSet())
        assertNull(dao.entry(food.id))
        assertNull(db.drinkDao().entry(drink.id))
        assertFalse("Too late to undo", sync.undoRemoval(removed))
        assertNull(dao.entry(food.id))
    }

    @Test fun `FL-19 a waiting entry is not retried or counted, and a stopped app leaves it pending`() = runBlocking {
        val food = logged()
        val drink = drink(synced = true, food.id)
        val removed = requireNotNull(sync.removeLocally(food, drink))
        assertEquals(setOf(food.id), sync.waitingForUndo.value)
        assertEquals(setOf(drink.id), drinks.waitingForUndo.value)
        sync.retry(day, ZoneOffset.UTC) { false }
        drinks.retry(drink.id)
        drinks.reviewedExisting(listOfNotNull(removed.drink?.pending))
        assertEquals(emptyList<String>(), health.calls)
        // A new process knows no wait: the row is still there and Retry all finishes it (HC-20).
        assertEquals("pending_delete", dao.entry(food.id)?.status)
        EntrySyncRepository(dao, health, settings, DrinkRepository(db, health, settings)).retry(day, ZoneOffset.UTC) { false }
        assertEquals(listOf("delete food"), health.calls)
        assertNull(dao.entry(food.id))
    }

    @Test fun `FL-19 a removal that fails after the wait stays pending with its reason`() = runBlocking {
        val removed = requireNotNull(sync.removeLocally(logged(), null))
        health.fail = true
        assertEquals("Couldn't remove from Health Connect", sync.finishRemoval(removed))
        assertEquals("Couldn't remove from Health Connect", dao.entry("food")?.sync_error)
        assertTrue(sync.waitingForUndo.value.isEmpty())
    }

    @Test fun `FL-19 Undo refuses when either row changed, and changes nothing`() = runBlocking {
        val food = logged()
        val drink = drink(synced = true, food.id)
        val removed = requireNotNull(sync.removeLocally(food, drink))
        db.drinkDao().delete(drink.id)
        assertFalse(sync.undoRemoval(removed))
        assertEquals("pending_delete", dao.entry(food.id)?.status)
        assertTrue(sync.waitingForUndo.value.isEmpty())
    }

    @Test fun `FL-19 an entry changed since the question is not removed`() = runBlocking {
        val food = logged()
        dao.updateEntries(listOf(food.copy(kcal = 120.0)))
        assertTrue(runCatching { sync.removeLocally(food, null) }.exceptionOrNull() is StaleLogRemoval)
        assertTrue(sync.waitingForUndo.value.isEmpty())
    }

    @Test fun `DH-51 a deleted drink comes back with its ID, version and link, and is deleted once after the wait`() = runBlocking {
        for (synced in listOf(true, false)) {
            val row = drink(synced)
            val removed = requireNotNull(drinks.removeLocally(row))
            assertNull("The reminder no longer counts it", db.drinkDao().latestLoggedConsumedAt())
            assertTrue(drinks.undoRemoval(removed))
            assertEquals(row, db.drinkDao().entry(row.id))
            assertEquals(1L, db.drinkDao().latestLoggedConsumedAt())
            assertEquals(emptyList<String>(), health.calls)
            drinks.finishRemoval(requireNotNull(drinks.removeLocally(row)))
            assertNull(db.drinkDao().entry(row.id))
            assertEquals(if (synced) listOf("deleteDrink drink") else emptyList(), health.calls)
            health.calls.clear()
        }
    }

    @Test fun `MF-22 a deleted food comes back whole, unless its barcode is on another food`() = runBlocking {
        val foods = MyFoodRepository(db)
        val food = MyFood(name = "Invented bar", brand = "Example", portion = 40.0, unit = "g", barcode = "01234567890128",
            aliases = listOf("bar"), ingredients = "Invented oats", nutrients = NutrientCatalog.required.associate { it.key to 1.0 })
        foods.save(food, "bar")
        db.myFoodCatalog().put(MyFoodCatalogReceipt("bar", "op", "owner", "{}", 1, "submitted"))
        val before = dao.foods()
        val receipt = db.myFoodCatalog().get("bar")
        val deleted = requireNotNull(foods.deleteForUndo("bar"))
        assertTrue(dao.foods().isEmpty())
        assertNull(db.myFoodCatalog().get("bar"))
        assertEquals("Invented bar", deleted.name)
        assertTrue(foods.undoDelete(deleted))
        assertEquals(before, dao.foods())
        assertEquals(receipt, db.myFoodCatalog().get("bar"))

        foods.deleteForUndo("bar")
        foods.save(food.copy(name = "Another bar"), "other")
        assertFalse(foods.undoDelete(deleted))
        assertEquals(listOf("other"), dao.foods().map { it.id })
        assertEquals(emptyList<String>(), health.calls)
    }

    @Test fun `MF-23 a barcode is changed or removed alone, and undo puts only the barcode back`() = runBlocking {
        val foods = MyFoodRepository(db)
        val food = MyFood(name = "Invented bar", brand = "Example", portion = 40.0, unit = "g", barcode = "01234567890128",
            aliases = listOf("bar"), nutrients = NutrientCatalog.required.associate { it.key to 1.0 })
        foods.save(food, "bar")
        db.myFoodCatalog().put(MyFoodCatalogReceipt("bar", "op", "owner", "{}", 1, "submitted"))
        val receipt = db.myFoodCatalog().get("bar")
        val saved = FoodReference("bar", food)
        assertNull(foods.removeBarcode(saved.copy(food = food.copy(name = "Stale"))))
        val removed = requireNotNull(foods.removeBarcode(saved))
        assertEquals(food.copy(barcode = null), foods.snapshot().single().food)
        assertTrue(foods.undoRemoveBarcode(removed))
        assertEquals(food, foods.snapshot().single().food)
        assertEquals(receipt, db.myFoodCatalog().get("bar"))

        // An edit made while Undo waits stays; a barcode saved elsewhere meanwhile is not taken back.
        val again = requireNotNull(foods.removeBarcode(saved))
        foods.save(food.copy(barcode = null, size = "40 g"), "bar")
        assertTrue(foods.undoRemoveBarcode(again))
        assertEquals(food.copy(size = "40 g"), foods.snapshot().single().food)
        val last = requireNotNull(foods.removeBarcode(FoodReference("bar", food.copy(size = "40 g"))))
        foods.save(food.copy(name = "Another bar"), "other")
        assertFalse(foods.undoRemoveBarcode(last))
        assertNull(foods.snapshot().single { it.id == "bar" }.food.barcode)
        assertEquals(emptyList<String>(), health.calls)
    }

    private class Recorder : HealthSyncGateway {
        val calls = mutableListOf<String>()
        var fail = false
        override val writePermission = "nutrition-write"
        override val readPermission = "nutrition-read"
        override val hydrationWritePermission = "hydration-write"
        override val ownPackageName = "com.example.fixture"
        override fun availability() = HealthConnectGateway.Availability.AVAILABLE
        override suspend fun grantedPermissions() = setOf(writePermission, hydrationWritePermission)
        override suspend fun hasWritePermission() = true
        override suspend fun write(items: List<FoodItem>): List<String> { calls += "write"; return emptyList() }
        override suspend fun delete(clientId: String) { if (fail) error("fixture"); calls += "delete $clientId" }
        override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> = emptyList()
        override suspend fun writeDrink(drink: DrinkEntry) { calls += "writeDrink" }
        override suspend fun deleteDrink(id: String) { calls += "deleteDrink $id" }
    }
}
