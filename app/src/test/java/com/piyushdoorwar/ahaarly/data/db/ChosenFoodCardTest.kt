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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** CF-20 to CF-26: the stored side of a Select food card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class ChosenFoodCardTest {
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
    private suspend fun shownScale(row: FoodEntry) = current(row).chosenAmount(dao.action(chosenAmountId(row.id))).scale
    private suspend fun logged(quantity: Double, unit: String, day: LocalDate, status: String, id: String, food: String = "dal") =
        dao.insertEntries(listOf(requireNotNull(savedFoodEntry(dal.food, food, day, 1.0, "cup", com.piyushdoorwar.ahaarly.core.model.MealType.LUNCH,
            java.time.LocalTime.NOON, lunchtime)).copy(id = id, quantity = quantity, unit = unit, status = status)))
    private fun sync() = EntrySyncRepository(dao, health, MutableStateFlow(settings), drinks)

    @Test fun `CF-20 MP-73 choosing adds the card at once, named only, with nothing written before Save`() = runBlocking {
        val row = choose()
        val messages = dao.messages("chat")
        assertEquals(listOf("Invented dal", "From My Foods"), messages.map { it.text })
        assertTrue(messages.last().isSelectFoodReply())
        assertEquals("proposed", row.status)
        assertEquals(0, health.writes)
        assertTrue(sync().approve(listOf(current(row)), emptyList(), zone, { false }))
        assertEquals(1, health.writes)
        assertEquals("synced", current(row).status)
    }

    @Test fun `CF-20 an unsaved card from an older version has Save too, other cards do not`() {
        fun reply(text: String?, content: String = "[{\"id\":\"toolu_local_1\"}]", model: String? = null) =
            ChatMessage("m", "2026-12-10", "assistant", text, api_content = content, created_at = 1, chat_id = "c", ai_model = model)
        assertTrue(reply("From My Foods. Review before saving.").isSelectFoodReply())
        assertTrue(reply("From My Foods").isSelectFoodReply())
        listOf("Entered by you", "From your meal plan", "Read from label", QUICK_REPLY, "Copied from Wed 9 Dec",
            "Scanned Invented bar. Review this item before saving.").forEach { assertFalse(it, reply(it).isSelectFoodReply()) }
        assertFalse("spec 40: Claude cannot make this card", reply("From My Foods", model = "any-model").isSelectFoodReply())
        assertFalse(reply("From My Foods", content = "[]").isSelectFoodReply())
    }

    @Test fun `CF-21 the card opens at the latest logged amount with today's values of the saved food`() = runBlocking {
        logged(3.0, "cup", today.minusDays(40), "synced", "old")
        logged(170.0, "g", today.minusDays(2), "confirmed", "waiting")
        logged(5.0, "cup", today.minusDays(1), "pending_delete", "deleted")
        logged(6.0, "cup", today, "proposed", "unsaved")
        logged(7.0, "cup", today, "synced", "other-food", food = "rice")
        val changed = dal.copy(food = dal.food.copy(nutrients = dal.food.nutrients + ("kcal" to 200.0)))
        val row = choose(changed)
        assertEquals(170.0 to "g", row.quantity to row.unit)
        assertEquals(400.0, row.kcal, 0.0)
    }

    @Test fun `CF-21 a first use or a unit that no longer converts opens at the saved serving`() = runBlocking {
        logged(2.0, "ladle", today.minusDays(1), "synced", "ladle")
        val row = choose()
        assertEquals(1.0 to "cup", row.quantity to row.unit)
        assertEquals(162.75, row.kcal, 0.0)
    }

    @Test fun `CF-22 chips never compound, and the amount and chip survive a restart`() = runBlocking {
        val row = choose()
        scale(row, 2.0)
        reopen()
        assertEquals(2.0, shownScale(row), 0.0)
        assertEquals(2.0, current(row).quantity, 0.0)
        val half = scale(row, 0.5)
        assertEquals(0.5, half.quantity, 0.0)
        assertEquals(dal.food.nutrients.mapValues { it.value / 2 }, half.foodItem().allValues())
        assertEquals(row.copy(updated_at = 9), scale(row, 1.0))
    }

    @Test fun `CF-22 BK-05 the 1x comes back with a backup`() = runBlocking {
        val row = choose()
        scale(row, 1.5)
        val snapshot = BackupSnapshot(listOf(current(row)), listOf(requireNotNull(dao.conversation("chat"))), dao.messages("chat"), emptyList(),
            dao.actionsForMessage(requireNotNull(row.proposal_message_id)), emptyList(), BackupProfile("Fixture"), BackupPreferences(), emptyMap())
        val bytes = ByteArrayOutputStream().also { BackupCodec.write(it, snapshot, "2026-12-10T00:00:00Z", "test") }.toByteArray()
        val restored = BackupCodec.read(bytes.inputStream(), temporary.newFolder())
        val amount = restored.entries.single().chosenAmount(restored.actions.single())
        assertEquals(1.5, amount.scale, 0.0)
        assertEquals(1.0, amount.quantity, 0.0)
        assertEquals(dal.food.nutrients, amount.values)
    }

    @Test fun `CF-22 a linked drink changes with the chip and never compounds`() = runBlocking {
        val row = choose(milk)
        suspend fun volume() = requireNotNull(db.drinkDao().linked(row.id)).volumeMl
        assertEquals(250.0, volume(), 0.0)
        scale(row, 2.0)
        assertEquals(500.0, volume(), 0.0)
        scale(row, 0.75)
        assertEquals(187.5, volume(), 0.0)
        scale(row, 1.0)
        assertEquals(250.0, volume(), 0.0)
        assertTrue(sync().approve(listOf(current(row)), db.drinkDao().proposal(row.proposal_message_id!!), zone, { false }))
        assertEquals(1, health.drinkWrites)
    }

    @Test fun `CF-22 an applied edit becomes the new 1x`() = runBlocking {
        val row = choose()
        val doubled = scale(row, 2.0)
        val edited = doubled.copy(quantity = 3.0, kcal = 488.25, protein_g = 27.0, carbs_g = 60.0, nutrients = "{\"sodium\":930.0}")
        drinks.editChosenFood(doubled, edited, emptySet(), dal.food, 9)
        assertEquals(1.0, shownScale(row), 0.0)
        assertNull(dao.action(chosenAmountId(row.id)))
        assertEquals(6.0, scale(row, 2.0).quantity, 0.0)
        assertEquals(1.5, scale(row, 0.5).quantity, 0.0)
    }

    @Test fun `CF-22 CF-23 the drink follows an edit in another unit, and typed figures are remembered`() = runBlocking {
        val latte = FoodReference("latte", milk.food.copy(name = "Invented latte", portion = 1.0, unit = "cup", equivalent_amount = 200.0, equivalent_unit = "ml"))
        val row = choose(latte)
        drinks.editChosenFood(row, row.copy(quantity = 400.0, unit = "ml", kcal = 333.0), setOf("kcal"), latte.food, 9)
        assertEquals(400.0, requireNotNull(db.drinkDao().linked(row.id)).volumeMl, 0.0)
        scale(row, 2.0)
        assertEquals(666.0, current(row).kcal, 0.0)
        assertEquals(setOf("kcal"), current(row).chosenAmount(dao.action(chosenAmountId(row.id))).typed)
    }

    @Test fun `CF-23 CF-24 a deleted saved food leaves the card able to scale and save`() = runBlocking {
        val row = choose()
        MyFoodRepository(db).delete("dal")
        assertEquals(325.5, scale(row, 2.0).kcal, 0.0)
        assertTrue(sync().approve(listOf(current(row)), emptyList(), zone, { false }))
    }

    @Test fun `CF-24 CF-04a a change to a row that moved on is refused, and only a Select food card has chips`() = runBlocking {
        val row = choose()
        dao.updateEntries(listOf(row.copy(name = "Changed")))
        try { drinks.setChosenScale(row, 2.0, 9); fail("stale") } catch (_: StaleProposalEdit) { }
        assertEquals(1.0, current(row).quantity, 0.0)
        val typed = chat().saveChosenFood("chat", today, row.copy(id = "typed", source = "manual", my_food_id = null,
            proposal_message_id = null), settings, lunchtime)
        try { drinks.setChosenScale(typed, 2.0, 9); fail("not a Select food card") } catch (_: IllegalStateException) { }
        assertEquals(1.0, current(typed).quantity, 0.0)
    }

    @Test fun `CF-24 repeated taps on Save write once, and the stored 1x leaves with the card`() = runBlocking {
        val row = choose()
        val shown = scale(row, 2.0)
        val sync = sync()
        val results = List(3) { async { sync.approve(listOf(shown), emptyList(), zone, { false }) } }.awaitAll()
        assertEquals(1, results.count { it })
        assertEquals(1, health.writes)
        assertNull(dao.action(chosenAmountId(row.id)))
        assertEquals(2.0, current(row).quantity, 0.0)
    }

    @Test fun `CF-24 an out-of-range value is never written and the card stays`() = runBlocking {
        val row = choose()
        val wrong = row.copy(kcal = 1e9)
        dao.updateEntries(listOf(wrong))
        try { sync().approve(listOf(wrong), emptyList(), zone, { false }); fail("HC-11") } catch (_: IllegalStateException) { }
        assertEquals("proposed", current(row).status)
        assertEquals(0, health.writes)
    }

    @Test fun `CF-26 the meal comes from the moment of choosing and stays`() = runBlocking {
        val lunch = choose()
        assertEquals("lunch", lunch.meal_type)
        assertEquals("dinner", choose(milk, at = today.atTime(18, 0).atZone(zone)).meal_type)
        // The first card is still open in the next band, and an edited time does not move its meal.
        val later = lunch.copy(eaten_at = lunch.eaten_at + 8 * 3_600_000)
        drinks.editChosenFood(current(lunch), later, emptySet(), dal.food, 9)
        assertEquals("lunch", current(lunch).meal_type)
    }

    @Test fun `CF-26 DC-03a 02h is dinner on the new date, and an earlier day is Other at 12h`() = runBlocking {
        val night = choose(daily = today.minusDays(1), at = today.atTime(2, 0).atZone(zone))
        assertEquals(today.toString() to "dinner", night.date to night.meal_type)
        val earlier = choose(milk, daily = today.minusDays(3))
        assertEquals(today.minusDays(3).toString() to "unknown", earlier.date to earlier.meal_type)
        assertEquals(12, Instant.ofEpochMilli(earlier.eaten_at).atOffset(zone).hour)
        assertNotNull(dao.entry(earlier.id))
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
