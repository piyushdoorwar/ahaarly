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
        assertEquals(2.0, shownScale(row))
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

    @Test fun `CF-22 BK-05 the opening amount comes back with a backup when only a row edit was made`() = runBlocking {
        val row = choose()
        edit(row, dal.food) { it.eaten(dal.food, 100.0, "g") }
        val snapshot = BackupSnapshot(listOf(current(row)), listOf(requireNotNull(dao.conversation("chat"))), dao.messages("chat"), emptyList(),
            dao.actionsForMessage(requireNotNull(row.proposal_message_id)), emptyList(), BackupProfile("Fixture"), BackupPreferences(), emptyMap())
        val bytes = ByteArrayOutputStream().also { BackupCodec.write(it, snapshot, "2026-12-10T00:00:00Z", "test") }.toByteArray()
        val restored = BackupCodec.read(bytes.inputStream(), temporary.newFolder())
        val amount = restored.entries.single().chosenAmount(restored.actions.single())
        assertNull(amount.chip)
        assertEquals(1.0 to "cup", amount.quantity to amount.unit)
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

    @Test fun `CF-22 a meal, date, time or name edit at 2x stays 2x, and 1x is still the opening amount after a restart`() = runBlocking {
        val row = choose()
        scale(row, 2.0)
        val edited = edit(row, dal.food) { it.copy(meal_type = "dinner", name = "Invented dal fry", eaten_at = it.eaten_at - 3_600_000) }
        assertEquals(2.0, shownScale(row))
        assertEquals(2.0 to "cup", edited.quantity to edited.unit)
        assertEquals(325.5, edited.kcal, 0.0)
        reopen()
        assertEquals(2.0, shownScale(row))
        val one = scale(row, 1.0)
        assertEquals(1.0 to "dinner", one.quantity to one.meal_type)
        assertEquals(dal.food.nutrients, one.foodItem().allValues())
    }

    @Test fun `CF-22 a typed amount selects its chip or none, and chips stay multiples of the opening amount in its unit`() = runBlocking {
        val row = choose()
        // The first change of the card is a row edit.
        edit(row, dal.food) { it.eaten(dal.food, 3.0, "cup") }
        assertNull(shownScale(row))
        reopen()
        assertNull(shownScale(row))
        assertEquals(2.0, scale(row, 2.0).quantity, 0.0)
        edit(row, dal.food) { it.eaten(dal.food, 0.5, "cup") }
        assertEquals(0.5, shownScale(row))
        edit(row, dal.food) { it.eaten(dal.food, 100.0, "g") }
        assertNull(shownScale(row))
        val back = scale(row, 1.0)
        assertEquals(1.0 to "cup", back.quantity to back.unit)
        assertEquals(dal.food.nutrients, back.foodItem().allValues())
        edit(row, dal.food) { it.eaten(dal.food, 170.0, "g") }
        assertEquals("170 g of 1 cup = 85 g is 2x", 2.0, shownScale(row))
    }

    @Test fun `CF-22 CF-03 a typed nutrient keeps its figure at the current amount and scales with later chips`() = runBlocking {
        val row = choose()
        scale(row, 2.0)
        assertEquals(300.0, edit(row, dal.food, setOf("kcal")) { it.copy(kcal = 300.0) }.kcal, 0.0)
        assertEquals(2.0, shownScale(row))
        val half = scale(row, 0.5)
        assertEquals(75.0, half.kcal, 0.0)
        assertEquals(4.5, half.protein_g, 0.0)
        assertEquals(setOf("kcal"), half.chosenAmount(dao.action(chosenAmountId(row.id))).typed)
    }

    @Test fun `CF-22 a card changed before its opening amount was kept uses the amount it shows`() = runBlocking {
        val row = choose()
        val message = requireNotNull(row.proposal_message_id)
        val values = dal.food.nutrients.entries.joinToString(",") { "\"${it.key}\":${it.value}" }
        dao.saveChosenAmount(ChatActionRow(chosenAmountId(row.id), message, CHOSEN_AMOUNT, "{\"quantity\":1.0,\"values\":{$values},\"typed\":[\"kcal\"]}"))
        assertEquals(1.0, shownScale(row))
        edit(row, dal.food) { it.eaten(dal.food, 170.0, "g") }
        val back = scale(row, 1.0)
        assertEquals(1.0 to "cup", back.quantity to back.unit)
        assertEquals(162.75, back.kcal, 0.0)
    }

    @Test fun `CF-22 CF-23 the drink follows an edit in another unit and returns with the opening amount`() = runBlocking {
        val latte = FoodReference("latte", milk.food.copy(name = "Invented latte", portion = 1.0, unit = "cup", equivalent_amount = 200.0, equivalent_unit = "ml"))
        val row = choose(latte)
        suspend fun volume() = requireNotNull(db.drinkDao().linked(row.id)).volumeMl
        edit(row, latte.food, setOf("kcal")) { it.eaten(latte.food, 300.0, "ml").copy(kcal = 333.0) }
        assertEquals(300.0, volume(), 0.0)
        assertEquals(1.5, shownScale(row))
        val doubled = scale(row, 2.0)
        assertEquals(2.0 to "cup", doubled.quantity to doubled.unit)
        assertEquals(444.0, doubled.kcal, 0.0)
        assertEquals(400.0, volume(), 0.0)
        assertEquals(setOf("kcal"), doubled.chosenAmount(dao.action(chosenAmountId(row.id))).typed)
    }

    @Test fun `CF-22 CF-23 with the saved food deleted a unit that cannot be compared selects no chip and 1x comes back whole`() = runBlocking {
        val row = choose(milk)
        MyFoodRepository(db).delete("milk")
        edit(row, null) { it.copy(quantity = 2.0, unit = "glass") }
        assertNull(shownScale(row))
        val one = scale(row, 1.0)
        assertEquals(250.0 to "ml", one.quantity to one.unit)
        assertEquals(milk.food.nutrients, one.foodItem().allValues())
        assertEquals(250.0, requireNotNull(db.drinkDao().linked(row.id)).volumeMl, 0.0)
    }

    private suspend fun off(row: FoodEntry) = dao.action(hydrationOffId(row.id))?.switchedOffDrink()

    @Test fun `CF-24b DH-36 hydration switched Off keeps its volume at the card's amount, also after a restart, and comes back On`() = runBlocking {
        val row = choose(milk)
        drinks.removeProposalDrink(requireNotNull(db.drinkDao().linked(row.id)))
        assertEquals(250.0, off(row)?.volumeMl)
        scale(row, 2.0)
        reopen()
        assertEquals(500.0, off(row)?.volumeMl)
        edit(row, milk.food) { it.eaten(milk.food, 300.0, "ml") }
        assertEquals(300.0, off(row)?.volumeMl)
        assertNull("nothing is linked, so Save writes no drink", db.drinkDao().linked(row.id))
        drinks.addProposalFluid(current(row), requireNotNull(off(row)).volumeMl)
        assertNull(off(row))
        assertEquals(300.0, requireNotNull(db.drinkDao().linked(row.id)).volumeMl, 0.0)
        assertEquals(500.0, scale(row, 2.0).let { requireNotNull(db.drinkDao().linked(row.id)).volumeMl }, 0.0)
    }

    @Test fun `CF-24b a volume I set is the one that is kept Off, and it leaves with the saved card`() = runBlocking {
        val row = choose(milk)
        val drink = requireNotNull(db.drinkDao().linked(row.id))
        drinks.updateProposalDrink(drink, drink.copy(volumeMl = 200.0))
        drinks.removeProposalDrink(requireNotNull(db.drinkDao().linked(row.id)))
        scale(row, 1.5)
        assertEquals(300.0, off(row)?.volumeMl)
        assertTrue(sync().approve(listOf(current(row)), emptyList(), zone, { false }))
        assertNull(off(row))
        assertEquals(1 to 0, health.writes to health.drinkWrites)
    }

    @Test fun `CF-24b BK-05 the Off choice comes back with a backup`() = runBlocking {
        val row = choose(milk)
        drinks.removeProposalDrink(requireNotNull(db.drinkDao().linked(row.id)))
        val snapshot = BackupSnapshot(listOf(current(row)), listOf(requireNotNull(dao.conversation("chat"))), dao.messages("chat"), emptyList(),
            dao.actionsForMessage(requireNotNull(row.proposal_message_id)), emptyList(), BackupProfile("Fixture"), BackupPreferences(), emptyMap())
        val bytes = ByteArrayOutputStream().also { BackupCodec.write(it, snapshot, "2026-12-10T00:00:00Z", "test") }.toByteArray()
        val restored = BackupCodec.read(bytes.inputStream(), temporary.newFolder()).actions.mapNotNull { it.switchedOffDrink() }.single()
        assertEquals(row.id to 250.0, restored.foodEntryId to restored.volumeMl)
    }

    @Test fun `CF-24b DH-36 on every other card Off is kept as well, follows an edit and leaves with its food`() = runBlocking {
        val copy = choose(milk)
        val typed = chat().saveChosenFood("chat", today, copy.copy(id = "typed", source = "manual", my_food_id = null, proposal_message_id = null),
            settings, lunchtime)
        drinks.addProposalFluid(typed, 250.0)
        drinks.removeProposalDrink(requireNotNull(db.drinkDao().linked("typed")))
        reopen()
        val now = current(typed)
        val less = now.copy(quantity = 200.0)
        drinks.editProposalFood(now, less) { dao.updateEntries(listOf(less)) }
        assertEquals(200.0, off(typed)?.volumeMl)
        assertNull(off(copy))
        drinks.editProposalFood(current(typed), null) { dao.removeProposalItem("typed") }
        assertNull(off(typed))
    }

    @Test fun `CF-24b figures left with scaling off belong to the new amount and later chips scale from them`() = runBlocking {
        val row = choose()
        edit(row, dal.food, dal.food.nutrients.keys) { it.copy(quantity = 2.0) }
        assertEquals(2.0 to 162.75, shownScale(row) to current(row).kcal)
        assertEquals(81.375, scale(row, 1.0).kcal, 0.0)
        assertEquals(4.5, scale(row, 1.0).protein_g, 0.0)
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
