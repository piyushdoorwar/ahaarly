package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.health.connect.client.records.NutritionRecord
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.health.HealthConnectBusy
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.MealType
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

/** FL-20, HC-21, HC-22 on a real database with a Health Connect that records what it is asked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class MealActionsTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
    private val dao = db.dayDao()
    private val health = Recorder()
    private val drinks = DrinkRepository(db, health, MutableStateFlow(Settings(photoDays = 7, hydrationSync = false)))
    private val sync = EntrySyncRepository(dao, health, MutableStateFlow(Settings(photoDays = 7)), drinks)
    private val day = LocalDate.parse("2026-12-10")
    private val zone = ZoneOffset.UTC

    @After fun close() = db.close()

    private fun at(day: LocalDate, time: String) = Instant.parse("${day}T$time:00Z").toEpochMilli()
    private suspend fun food(id: String, time: String = "13:00", on: LocalDate = day, status: String = "synced", date: LocalDate = on) =
        FoodEntry(id, date.toString(), at(on, time), 0, "lunch", "Invented $id", null, 100.0, "g", 100.0, 5.0, 11.0, 4.0, null, "{}",
            "high", null, proposal_message_id = null, status = status, hc_record_id = "hc-$id", hc_version = 3, created_at = 1, updated_at = 2)
            .also { dao.insertEntries(listOf(it)) }

    @Test fun `FL-20 another day keeps each clock time on its food day, another meal keeps the times`() = runBlocking {
        val noon = food("dal")
        val late = food("tea", "01:30", on = day.plusDays(1), date = day) // 01:30 still belongs to the 10th
        val target = day.minusDays(2)
        val moved = MealMove.move(listOf(noon, late), MealType.DINNER, target, zone)
        assertEquals(listOf(at(target, "13:00"), at(target.plusDays(1), "01:30")), moved.map { it.eaten_at })
        assertTrue(moved.all { it.date == target.toString() && it.meal_type == "dinner" })
        assertEquals(listOf(noon.eaten_at, late.eaten_at), MealMove.move(listOf(noon, late), MealType.SNACK, day, zone).map { it.eaten_at })
        assertEquals(MealMove.LATER, MealMove.issue(listOf(noon), MealMove.move(listOf(noon), MealType.LUNCH, day.plusDays(1), zone),
            Instant.parse("${day.plusDays(1)}T09:00:00Z")))
        assertNotNull(MealMove.issue(listOf(noon), listOf(noon), Instant.now()))
    }

    @Test fun `FL-20 a move updates in place, drinks follow, and one refused write leaves the others`() = runBlocking {
        val dal = food("dal"); val lassi = food("lassi", "13:05")
        val drink = DrinkEntry("drink", day.toString(), lassi.eaten_at, 0, "Invented lassi", false, 100.0, foodEntryId = lassi.id,
            status = DRINK_LOCAL, syncVersion = 1, mayBeSynced = false).also { db.drinkDao().insert(it) }
        val target = day.minusDays(1)
        val moved = MealMove.move(listOf(dal, lassi), MealType.DINNER, target, zone)
        health.refuse = setOf(dal.id)
        sync.approveMove(listOf(ReviewedFoodEdit(dal, moved[0], null), ReviewedFoodEdit(lassi, moved[1], drink)), zone, { false })
        assertEquals(2, dao.entries(target.toString()).size)
        assertTrue(dao.entries(day.toString()).isEmpty())
        assertEquals("sync_failed", dao.entry("dal")?.status)
        assertEquals("synced", dao.entry("lassi")?.status)
        assertEquals(listOf(4L, 4L), dao.entries(target.toString()).map { it.hc_version })
        assertEquals(target.toString() to moved[1].eaten_at, db.drinkDao().entry("drink")?.let { it.date to it.consumedAt })
    }

    @Test fun `FL-20 a move with one changed entry moves nothing`() = runBlocking {
        val dal = food("dal"); val rice = food("rice")
        val moved = MealMove.move(listOf(dal, rice), MealType.DINNER, day, zone)
        dao.updateEntries(listOf(rice.copy(kcal = 1.0)))
        val failure = runCatching { sync.approveMove(listOf(dal, rice).zip(moved) { a, b -> ReviewedFoodEdit(a, b, null) }, zone, { false }) }
        assertTrue(failure.exceptionOrNull() is StaleFoodEdit)
        assertEquals(dal, dao.entry("dal"))
        assertTrue(health.calls.isEmpty())
    }

    @Test fun `FL-20 a meal is removed and brought back all or nothing`() = runBlocking {
        val rows = listOf(food("dal"), food("rice"), food("curd"))
        val removed = sync.removeLocally(rows.map { it to null })
        assertEquals("Removed 3 items from Lunch", MealMove.removedText(removed.map { it.original }, MealType.LUNCH))
        assertTrue(rows.all { dao.entry(it.id)?.status == "pending_delete" })
        assertTrue(sync.undoRemoval(removed))
        assertEquals(rows, rows.map { dao.entry(it.id) })
        assertTrue(health.calls.isEmpty())

        val again = sync.removeLocally(rows.map { it to null })
        dao.finishDelete("rice")
        assertFalse(sync.undoRemoval(again))
        assertEquals("pending_delete", dao.entry("dal")?.status)

        dao.updateEntries(listOf(rows[2].copy(kcal = 5.0)))
        assertTrue(runCatching { sync.removeLocally(listOf(rows[0] to null, rows[2] to null)) }.exceptionOrNull() is StaleLogRemoval)
    }

    @Test fun `FL-20 the question names five and counts the rest`() = runBlocking {
        assertEquals("Invented 1, Invented 2, Invented 3, Invented 4, Invented 5 and 3 more", MealMove.names((1..8).map { food("$it") }))
    }

    @Test fun `HC-21 using Health Connect's values changes the entry and writes nothing`() = runBlocking {
        val dal = food("dal")
        val held = dal.copy(kcal = 150.0, carbs_g = 20.0, hc_version = 9)
        assertTrue(sync.adoptHealthValues(dal, held))
        val now = requireNotNull(dao.entry("dal"))
        assertEquals(listOf(150.0, 20.0), listOf(now.kcal, now.carbs_g))
        assertEquals("synced" to 9L, now.status to now.hc_version)
        assertTrue(health.calls.isEmpty())
        assertFalse("the entry changed since the review", sync.adoptHealthValues(dal, held))
    }

    @Test fun `HC-21 keeping Ahaarly's values writes above the version Health Connect holds`() = runBlocking {
        val dal = food("dal")
        sync.approveEdit(dal, dal.copy(hc_version = 9), null, zone, { false })
        assertEquals(10L, dao.entry("dal")?.hc_version)
    }

    @Test fun `HC-22 a busy answer on day 2 of 5 leaves days 2 to 5 waiting and asks nothing more`() = runBlocking {
        val days = (0..4).map { day.plusDays(it.toLong()) }
        days.forEachIndexed { i, on -> food("f$i", on = on, status = "sync_failed") }
        health.busyAfter = 1
        val left = NutritionRetrySelection.retryAffectedDays({ days.map { it.toString() } }) { sync.retry(it, zone) { false } }
        assertEquals(days.drop(1), left)
        assertEquals("one write that worked, one refused", 2, health.calls.size)
        assertEquals("synced", dao.entry("f0")?.status)
        assertEquals("confirmed" to HealthConnectBusy.MESSAGE, dao.entry("f1")?.let { it.status to it.sync_error })
        assertTrue((2..4).all { dao.entry("f$it")?.status == "sync_failed" })
        health.busyAfter = null
        assertTrue(NutritionRetrySelection.retryAffectedDays({ left.map { it.toString() } }) { sync.retry(it, zone) { false } }.isEmpty())
        assertTrue((0..4).all { dao.entry("f$it")?.status == "synced" })
    }

    private class Recorder : HealthSyncGateway {
        val calls = mutableListOf<String>()
        var refuse = emptySet<String>()
        var busyAfter: Int? = null
        private fun call(name: String) {
            calls += name
            if (busyAfter?.let { calls.size > it } == true) throw HealthConnectBusy()
        }
        override val writePermission = "nutrition-write"
        override val readPermission = "nutrition-read"
        override val hydrationWritePermission = "hydration-write"
        override val ownPackageName = "com.example.fixture"
        override fun availability() = HealthConnectGateway.Availability.AVAILABLE
        override suspend fun grantedPermissions() = setOf(writePermission, hydrationWritePermission)
        override suspend fun hasWritePermission() = true
        override suspend fun write(items: List<FoodItem>): List<String> {
            call("write " + items.joinToString { it.id })
            if (items.any { it.id in refuse }) error("refused")
            return items.map { "hc-" + it.id }
        }
        override suspend fun delete(clientId: String) = call("delete $clientId")
        override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> = emptyList()
        override suspend fun writeDrink(drink: DrinkEntry) = call("writeDrink")
        override suspend fun deleteDrink(id: String) = call("deleteDrink")
    }
}
