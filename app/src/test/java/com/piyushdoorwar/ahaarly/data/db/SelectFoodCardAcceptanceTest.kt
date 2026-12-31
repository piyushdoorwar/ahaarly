package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.health.connect.client.records.NutritionRecord
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.data.backup.BackupCodec
import com.piyushdoorwar.ahaarly.data.backup.BackupPreferences
import com.piyushdoorwar.ahaarly.data.backup.BackupProfile
import com.piyushdoorwar.ahaarly.data.backup.BackupSnapshot
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Black-box tests from the spec for CF-20 to CF-26: what stays stored on a Select food card. Every food is invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class SelectFoodCardAcceptanceTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var file: java.io.File
    private lateinit var db: AhaarlyDatabase
    private val dao get() = db.dayDao()
    private val health = Health()
    private val settings = Settings(photoDays = 7, hydrationSync = true)
    private val drinks get() = DrinkRepository(db, health, MutableStateFlow(settings))
    private val today = LocalDate.parse("2026-12-10")
    private val zone = ZoneOffset.UTC
    private val lunchtime = today.atTime(13, 5).atZone(zone)
    private val dal = FoodReference("dal", MyFood(name = "Invented dal", portion = 1.0, unit = "cup", equivalent_amount = 85.0,
        equivalent_unit = "g", nutrients = mapOf("kcal" to 162.75, "protein_g" to 9.0, "carbs_g" to 20.0, "fat_g" to 0.0, "sodium" to 310.0)))
    private val milk = FoodReference("milk", MyFood(name = "Invented milk", portion = 250.0, unit = "ml", counts_in_hydration = true,
        nutrients = mapOf("kcal" to 150.0, "protein_g" to 8.0, "carbs_g" to 12.0, "fat_g" to 8.0)))

    @Before fun open() { file = temporary.newFile("chosen.db"); reopen() }
    @After fun close() = db.close()

    private fun reopen() {
        if (::db.isInitialized) db.close()
        db = Room.databaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java, file.path)
            .allowMainThreadQueries().build()
    }

    private fun chat(): DayChatRepository {
        val context = RuntimeEnvironment.getApplication()
        return DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
    }

    private suspend fun choose(ref: FoodReference = dal, daily: LocalDate? = today, at: java.time.ZonedDateTime = lunchtime): FoodEntry {
        MyFoodRepository(db).save(ref.food, ref.id)
        return chat().chooseSavedFood("chat", daily, ref, settings, at)
    }

    private suspend fun current(row: FoodEntry) = requireNotNull(dao.entry(row.id))
    private suspend fun scale(row: FoodEntry, to: Double): FoodEntry { drinks.setChosenScale(current(row), to, 9); return current(row) }
    private suspend fun shownScale(row: FoodEntry) = current(row).chosenAmount(dao.action(chosenAmountId(row.id))).chip
    private suspend fun edit(row: FoodEntry, food: MyFood?, typed: Set<String> = emptySet(), change: (FoodEntry) -> FoodEntry): FoodEntry {
        val now = current(row)
        drinks.editChosenFood(now, change(now), typed, food, 9)
        return current(row)
    }
    private fun FoodEntry.eaten(food: MyFood, quantity: Double, unit: String): FoodEntry =
        withAmount(com.piyushdoorwar.ahaarly.core.chat.ChosenAmount(quantity, requireNotNull(food.scale(quantity, unit)), unit = unit), 9)
    private suspend fun logged(quantity: Double, unit: String, day: LocalDate, status: String, id: String, food: String = "dal") =
        dao.insertEntries(listOf(requireNotNull(savedFoodEntry(dal.food, food, day, 1.0, "cup", com.piyushdoorwar.ahaarly.core.model.MealType.LUNCH,
            java.time.LocalTime.NOON, lunchtime)).copy(id = id, quantity = quantity, unit = unit, status = status)))
    private fun sync() = EntrySyncRepository(dao, health, MutableStateFlow(settings), drinks)

    @Test fun `CF-21 CF-24a latest is by time eaten, then by time created`() = runBlocking {
        logged(4.0, "cup", today.minusDays(3), "synced", "eaten-earlier-added-last")
        logged(2.0, "cup", today.minusDays(2), "synced", "first")
        logged(3.0, "cup", today.minusDays(2), "synced", "second")
        dao.updateEntries(listOf(requireNotNull(dao.entry("eaten-earlier-added-last")).copy(created_at = 900),
            requireNotNull(dao.entry("first")).copy(created_at = 500), requireNotNull(dao.entry("second")).copy(created_at = 400)))
        assertEquals(2.0, choose().quantity, 0.0)
    }

    @Test fun `CF-21 the next card opens at the amount just saved, as its own 1x`() = runBlocking {
        val first = choose()
        scale(first, 1.5)
        assertTrue(sync().approve(listOf(current(first)), emptyList(), zone, { false }))
        val next = choose(at = lunchtime.plusMinutes(5))
        assertEquals(1.5 to "cup", next.quantity to next.unit)
        assertEquals(1.0, shownScale(next))
        assertEquals(3.0, scale(next, 2.0).quantity, 0.0)
        assertEquals("the saved entry is not touched", 1.5, current(first).quantity, 0.0)
    }

    @Test fun `CF-22 two open cards of the same food keep their own amounts`() = runBlocking {
        val one = choose()
        val two = choose()
        scale(one, 2.0)
        scale(two, 0.5)
        reopen()
        assertEquals(2.0 to 0.5, shownScale(one) to shownScale(two))
        assertEquals(2.0 to 0.5, current(one).quantity to current(two).quantity)
        assertTrue(sync().approve(listOf(current(one)), emptyList(), zone, { false }))
        assertEquals("proposed", current(two).status)
        assertEquals(1, health.writes)
    }

    @Test fun `CF-24 DH-36 hydration switched Off stays Off through chips, a row edit and a restart`() = runBlocking {
        val row = choose(milk)
        suspend fun linked() = db.drinkDao().linked(row.id)
        drinks.removeProposalDrink(requireNotNull(linked()))
        scale(row, 2.0)
        assertNull(linked())
        reopen()
        edit(row, milk.food) { it.eaten(milk.food, 300.0, "ml") }
        assertNull(linked())
        assertTrue(sync().approve(listOf(current(row)), emptyList(), zone, { false }))
        assertEquals(1 to 0, health.writes to health.drinkWrites)
    }

    @Test fun `CF-22 many chip taps end where one tap would`() = runBlocking {
        val row = choose()
        repeat(20) { listOf(0.75, 1.5, 0.5, 2.0).forEach { chip -> scale(row, chip) } }
        val end = scale(row, 0.75)
        assertEquals(0.75, end.quantity, 0.0)
        assertEquals(dal.food.nutrients.mapValues { it.value * 0.75 }, end.foodItem().allValues())
    }

    @Test fun `CF-26 DC-03 each boundary minute sets the meal and the date of the card`() = runBlocking {
        for ((clock, meal) in listOf("00:00" to "dinner", "03:59" to "dinner", "04:00" to "breakfast", "10:59" to "breakfast", "11:00" to "lunch",
            "14:59" to "lunch", "15:00" to "snack", "17:59" to "snack", "18:00" to "dinner", "23:59" to "dinner")) {
            val now = today.atTime(java.time.LocalTime.parse(clock)).atZone(zone)
            val chatDay = if (now.hour < 4) today.minusDays(1) else today
            val row = choose(daily = chatDay, at = now)
            assertEquals(clock, meal to today.toString(), row.meal_type to row.date)
            assertEquals(clock, now.toInstant(), Instant.ofEpochMilli(row.eaten_at))
        }
    }

    @Test fun `CF-26 DC-03a the chat of the evening before is an earlier day from 04 00`() = runBlocking {
        val row = choose(daily = today.minusDays(1), at = today.atTime(4, 0).atZone(zone))
        assertEquals(today.minusDays(1).toString() to "unknown", row.date to row.meal_type)
        assertEquals(12, Instant.ofEpochMilli(row.eaten_at).atOffset(zone).hour)
    }

    private class Health : HealthSyncGateway {
        var writes = 0
        var drinkWrites = 0
        override val writePermission = "nutrition-write"
        override val readPermission = "nutrition-read"
        override val hydrationWritePermission = "hydration-write"
        override val ownPackageName = "com.example.fixture"
        override fun availability() = HealthConnectGateway.Availability.AVAILABLE
        override suspend fun grantedPermissions() = setOf(writePermission, hydrationWritePermission)
        override suspend fun hasWritePermission() = true
        override suspend fun write(items: List<FoodItem>): List<String> { writes++; return items.map { "record-${it.id}" } }
        override suspend fun delete(clientId: String) = Unit
        override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> = emptyList()
        override suspend fun writeDrink(drink: DrinkEntry) { drinkWrites++ }
        override suspend fun deleteDrink(id: String) = Unit
    }
}
