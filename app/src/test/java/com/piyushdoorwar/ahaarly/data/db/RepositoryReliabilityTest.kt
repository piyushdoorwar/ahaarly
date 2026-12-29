package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.HydrationRecord
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.health.hydrationRecord
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.lookup.WebFood
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.core.chat.QuickItem
import com.piyushdoorwar.ahaarly.core.chat.QuickRead
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSave
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveState
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveResult
import com.piyushdoorwar.ahaarly.data.catalog.catalogDraftExpired
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import java.time.Instant
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** RL-28: real generated Room DAOs/transactions, with no device or network Health Connect. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class RepositoryReliabilityTest {
    private lateinit var db: AhaarlyDatabase
    private lateinit var dao: DayDao
    private lateinit var health: FakeHealth
    private lateinit var drinks: DrinkRepository
    private lateinit var sync: EntrySyncRepository
    private val settings = MutableStateFlow(Settings(photoDays = 7, hydrationSync = true))
    private val date = LocalDate.parse("2026-12-10")
    private val zone = ZoneOffset.UTC
    private val time = date.atTime(12, 0).toInstant(zone).toEpochMilli()

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
        dao = db.dayDao()
        health = FakeHealth()
        drinks = DrinkRepository(db, health, settings)
        sync = EntrySyncRepository(dao, health, settings, drinks)
    }

    @Test fun `RSI-03 persisted duplicate identity audit counts distinct remote rows only`() {
        val observed = observedNutritionIdentities(setOf("a", "b", "c", "missing"), listOf(
            "a" to "record-1", "a" to "record-1", "a" to "record-2",
            "b" to "record-3", "b" to "record-3", "c" to "", "foreign" to "record-4", null to "record-5"))
        assertEquals(mapOf("a" to true, "b" to false), observed)
    }

    @Test fun `RSI-03 no authorized read stays unobserved rather than zero duplicate success`() = runBlocking {
        val audits = mutableListOf<com.piyushdoorwar.ahaarly.core.telemetry.WriteAuditSummary>()
        val audited = EntrySyncRepository(dao, health, settings, drinks, startWriteAudit = { { audits += it } })
        val food = proposal()
        assertTrue(audited.approve(listOf(food), emptyList(), zone, { false }))
        assertEquals(listOf(com.piyushdoorwar.ahaarly.core.telemetry.WriteAuditSummary(0, 0, 1)), audits)
        assertEquals(1, health.writes)
    }

    @After fun close() { db.close() }

    private fun row(id: String = "00000000-0000-4000-8000-000000000001", message: String = "message") = FoodEntry(
        id = id, date = date.toString(), eaten_at = time, eaten_at_offset = 0, meal_type = "lunch",
        name = "Invented snack", brand = null, quantity = 100.0, unit = "g", kcal = 100.0,
        protein_g = 5.0, carbs_g = 11.0, fat_g = 4.0, fiber_g = null, nutrients = "{}",
        confidence = "high", note = null, proposal_message_id = message, created_at = time, updated_at = time,
    )

    private suspend fun proposal(food: FoodEntry = row()): FoodEntry {
        dao.insert(ChatMessage(requireNotNull(food.proposal_message_id), food.date, "assistant", "Review",
            api_content = "[]", created_at = time, chat_id = "chat"))
        dao.insertEntries(listOf(food))
        return food
    }

    @Test fun `catalog drafts retain their original age and opt-out only clears pending shares`() = runBlocking {
        val messageId = requireNotNull(proposal().proposal_message_id)
        val draft = CatalogDraftSubmission("01234567890128", "Invented snack", basis = "g",
            nutrients = mapOf("kcal" to 100.0), source = "label_photo", appVersion = "1.2.3", capture = "chat")
        val pending = PendingPackagedShare("account", draft, time)
        val payload = Json.encodeToString(pending)
        dao.insertAction(ChatActionRow("to-enqueue", messageId, PACKAGED_SHARE, payload, "ready"))
        dao.insertAction(ChatActionRow("awaiting-consent", messageId, PACKAGED_SHARE,
            Json.encodeToString(pending.copy(createdAt = null)), "consent"))
        dao.insertAction(ChatActionRow("already-queued", messageId, PACKAGED_SHARE, payload, "queued"))
        dao.insertAction(ChatActionRow("already-shared", messageId, PACKAGED_SHARE, payload, "shared"))
        dao.insertAction(ChatActionRow("other-action", messageId, PACKAGED_SAVE, "{}", "ready"))

        val recoverable = dao.pendingPackagedShares().associateBy { it.id }
        assertEquals(setOf("to-enqueue", "awaiting-consent"), recoverable.keys)
        val savedTime = requireNotNull(recoverable["to-enqueue"]?.packagedShare()?.createdAt)
        assertEquals(time, savedTime)
        val expiry = time + Duration.ofDays(7).toMillis()
        assertFalse(catalogDraftExpired(savedTime, expiry - 1))
        assertTrue(catalogDraftExpired(savedTime, expiry))
        assertNull(requireNotNull(recoverable["awaiting-consent"]?.packagedShare()).createdAt)

        dao.cancelPackagedShares()
        assertTrue(dao.pendingPackagedShares().isEmpty())
        assertEquals("not_shared", dao.action("to-enqueue")?.state)
        assertEquals("not_shared", dao.action("awaiting-consent")?.state)
        assertEquals("not_shared", dao.action("already-queued")?.state)
        assertEquals("shared", dao.action("already-shared")?.state)
        assertEquals("ready", dao.action("other-action")?.state)
    }

    @Test fun `RL-28 HC-06 HC-07 CF-11 proposal never writes before review and repeated confirmation is a no-op`() = runBlocking {
        val food = proposal()
        sync.retry(date, zone) { false }
        assertEquals("proposed", dao.entry(food.id)?.status)
        assertTrue(health.food.isEmpty())
        assertTrue(sync.approve(listOf(food), emptyList(), zone, { false }))
        assertFalse(sync.approve(listOf(food), emptyList(), zone, { false }))
        assertEquals(1, health.food.size)
        assertEquals(1, health.writes)
        assertEquals("synced", dao.entry(food.id)?.status)
        assertEquals(food.id, health.food.values.single().id)
    }

    @Test fun `RL-28 HC-08 failed write keeps the local row and retry upserts the same client id`() = runBlocking {
        val food = proposal()
        health.failWrite = true
        assertTrue(sync.approve(listOf(food), emptyList(), zone, { false }))
        assertEquals("sync_failed", dao.entry(food.id)?.status)
        assertNotNull(dao.entry(food.id)?.sync_error)
        health.failWrite = false
        sync.retryEntry(food.id, zone) { false }
        assertEquals("synced", dao.entry(food.id)?.status)
        assertNull(dao.entry(food.id)?.sync_error)
        assertEquals(setOf(food.id), health.food.keys)
        assertEquals(1L, health.food.getValue(food.id).hcVersion)
    }

    @Test fun `RSI-05 lost nutrition response is reconciled before a second write`() = runBlocking {
        val food = proposal()
        health.failAfterWrite = true
        assertTrue(sync.approve(listOf(food), emptyList(), zone, { false }))
        assertEquals("sync_failed", dao.entry(food.id)?.status)
        health.failAfterWrite = false
        health.enableNutritionRead()
        sync.retryEntry(food.id, zone) { true }
        assertEquals("synced", dao.entry(food.id)?.status)
        assertEquals(1, health.writes)
        assertEquals(setOf(food.id), health.food.keys)
        assertEquals(1L, dao.entry(food.id)?.hc_version)
    }

    @Test fun `RSI-05 interrupted confirmation can retry the same local receipt without read permission`() = runBlocking {
        val food = proposal()
        health.cancelAfterWrite = true
        try {
            sync.approve(listOf(food), emptyList(), zone, { false })
            fail("Expected interruption")
        } catch (_: CancellationException) { }
        assertEquals("confirmed", dao.entry(food.id)?.status)
        health.cancelAfterWrite = false
        sync.retryEntry(food.id, zone) { false }
        assertEquals("synced", dao.entry(food.id)?.status)
        assertEquals(2, health.writes)
        assertEquals(setOf(food.id), health.food.keys)
        assertEquals(1L, health.food.getValue(food.id).hcVersion)
    }

    @Test fun `RSI-05 batch retry preserves a reconciled receipt when another write fails`() = runBlocking {
        val first = proposal()
        health.failAfterWrite = true
        assertTrue(sync.approve(listOf(first), emptyList(), zone, { false }))
        health.failAfterWrite = false
        val second = proposal(row(id = "00000000-0000-4000-8000-000000000009", message = "second"))
        health.failWrite = true
        assertTrue(sync.approve(listOf(second), emptyList(), zone, { false }))
        health.enableNutritionRead()
        sync.retry(date, zone) { true }
        assertEquals("synced", dao.entry(first.id)?.status)
        assertEquals("sync_failed", dao.entry(second.id)?.status)
        assertEquals(setOf(first.id), health.food.keys)
        assertEquals(3, health.writes)
    }

    @Test fun `RSI-05 retry cannot adopt conflicting equal or newer remote receipt`() = runBlocking {
        val food = proposal()
        health.failAfterWrite = true
        assertTrue(sync.approve(listOf(food), emptyList(), zone, { false }))
        health.failAfterWrite = false
        val stored = health.food.getValue(food.id)
        health.enableNutritionRead()
        health.food[food.id] = stored.copy(name = "Different food")
        sync.retry(date, zone) { true }
        assertEquals("sync_failed", dao.entry(food.id)?.status)
        assertTrue(requireNotNull(dao.entry(food.id)?.sync_error).contains("Conflicting"))
        health.food[food.id] = stored.copy(hcVersion = stored.hcVersion + 1)
        sync.retryEntry(food.id, zone) { true }
        assertEquals("sync_failed", dao.entry(food.id)?.status)
        assertEquals(1, health.writes)
        assertEquals(2L, health.food.getValue(food.id).hcVersion)
    }

    @Test fun `RL-28 HC-09 HC-10 edit increments version and failed deletion retries before removing Room row`() = runBlocking {
        val food = proposal()
        sync.approve(listOf(food), emptyList(), zone, { false })
        val original = requireNotNull(dao.entry(food.id))
        sync.approveEdit(original, original.copy(name = "Edited snack"), null, zone, { false })
        val edited = requireNotNull(dao.entry(food.id))
        assertEquals(2L, edited.hc_version)
        assertEquals(2L, health.food.getValue(food.id).hcVersion)
        assertEquals("Edited snack", health.food.getValue(food.id).name)
        assertEquals(1, health.food.size)
        health.beforeDelete = { id -> assertEquals("pending_delete", dao.entry(id)?.status) }
        health.failDelete = true
        assertNotNull(sync.delete(edited, null))
        assertEquals("pending_delete", dao.entry(food.id)?.status)
        assertNotNull(dao.entry(food.id)?.sync_error)
        assertTrue(food.id in health.food)
        health.failDelete = false
        sync.retry(date, zone) { false }
        assertNull(dao.entry(food.id))
        assertTrue(health.food.isEmpty())
        assertEquals(listOf(food.id, food.id), health.deletes)
    }

    @Test fun `RL-28 DH-13 proposed drink waits for review and retry preserves hydration identity`() = runBlocking {
        val food = proposal()
        val drink = DrinkEntry("00000000-0000-4000-8000-000000000002", food.date, time, 0, "Water",
            true, 250.0, proposalMessageId = food.proposal_message_id, status = DRINK_PROPOSED)
        db.drinkDao().insert(drink)
        drinks.retry(drink.id)
        assertTrue(health.hydration.isEmpty())
        health.failDrink = true
        assertTrue(sync.approve(listOf(food), listOf(drink), zone, { false }))
        assertEquals(DRINK_PENDING, db.drinkDao().entry(drink.id)?.status)
        assertTrue(requireNotNull(db.drinkDao().entry(drink.id)).mayBeSynced)
        health.failDrink = false
        drinks.retry(drink.id)
        val saved = requireNotNull(db.drinkDao().entry(drink.id))
        assertEquals(DRINK_SYNCED, saved.status)
        assertEquals(setOf(drink.id), health.hydration.keys)
        drinks.save(saved.copy(volumeMl = 300.0))
        val edited = requireNotNull(db.drinkDao().entry(drink.id))
        assertEquals(2L, edited.syncVersion)
        assertEquals(300.0, health.hydration.getValue(drink.id).volumeMl, 0.0)
        health.failDrinkDelete = true
        drinks.delete(edited)
        assertEquals(DRINK_DELETING, db.drinkDao().entry(drink.id)?.status)
        health.failDrinkDelete = false
        drinks.retry(drink.id)
        assertNull(db.drinkDao().entry(drink.id))
        assertTrue(health.hydration.isEmpty())
    }

    @Test fun `RL-28 DH-13 repeated water-only approval does not sync twice`() = runBlocking {
        val message = "water-review"
        dao.insert(ChatMessage(message, date.toString(), "assistant", "Review",
            api_content = "[]", created_at = time, chat_id = "chat"))
        val drink = DrinkEntry("00000000-0000-4000-8000-000000000003", date.toString(), time, 0,
            "Water", true, 250.0, proposalMessageId = message, status = DRINK_PROPOSED)
        db.drinkDao().insert(drink)
        assertTrue(sync.approve(emptyList(), listOf(drink), zone, { false }))
        assertFalse(sync.approve(emptyList(), listOf(drink), zone, { false }))
        assertEquals(1, health.drinkWrites)
        assertEquals(DRINK_SYNCED, db.drinkDao().entry(drink.id)?.status)
        assertTrue(health.food.isEmpty())
    }

    @Test fun `RL-28 DH-13 a mismatched linked drink rolls back the entire approval`() = runBlocking {
        val food = proposal()
        val drink = DrinkEntry("00000000-0000-4000-8000-000000000004", food.date, time + 1000, 0,
            "Invented drink", false, 250.0, foodEntryId = food.id,
            proposalMessageId = food.proposal_message_id, status = DRINK_PROPOSED)
        db.drinkDao().insert(drink)
        try {
            sync.approve(listOf(food), listOf(drink), zone, { false })
            fail("Expected invalid linked drink to roll back")
        } catch (_: IllegalStateException) { }
        assertEquals(food, dao.entry(food.id))
        assertEquals(drink, db.drinkDao().entry(drink.id))
        assertTrue(health.food.isEmpty())
        assertTrue(health.hydration.isEmpty())
    }

    @Test fun `RL-28 QE-05 DayChatRepository persists local review atomically without writing health data`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val read = QuickRead(listOf(QuickItem.Food("Invented snack", 100.0, "g", MealType.fromKey("lunch"),
            mapOf("kcal" to 100.0, "protein_g" to 5.0, "carbs_g" to 11.0, "fat_g" to 4.0)),
            QuickItem.Water(250.0)), true)
        chat.saveLocalTurn("chat", date, "Invented snack and water", read, settings.value, now)
        val messages = dao.messages("chat")
        assertEquals(listOf("user", "assistant"), messages.map { it.role })
        val food = dao.entries(date.toString()).single()
        val drink = db.drinkDao().all().single()
        assertEquals("proposed", food.status)
        assertEquals(DRINK_PROPOSED, drink.status)
        assertEquals(messages.last().id, food.proposal_message_id)
        assertEquals(messages.last().id, drink.proposalMessageId)
        assertTrue(db.backupDao().loggedFoodIds().isEmpty())
        assertTrue(db.drinkDao().loggedIds().isEmpty())
    }

    private suspend fun localFluidTurn(flag: Boolean?, unit: String, amount: Double): List<DrinkEntry> {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val food = MyFood("Invented fizzy water", portion = if (unit == "ml") 100.0 else 40.0, unit = unit,
            nutrients = mapOf("kcal" to 0.0, "protein_g" to 0.0, "carbs_g" to 0.0, "fat_g" to 0.0), counts_in_hydration = flag)
        val values = mapOf("kcal" to 0.0, "protein_g" to 0.0, "carbs_g" to 0.0, "fat_g" to 0.0)
        val read = QuickRead(listOf(QuickItem.Food("Invented fizzy water", amount, unit, MealType.fromKey("lunch"), values,
            com.piyushdoorwar.ahaarly.core.model.FoodReference("saved-food-1", food))), true)
        chat.saveLocalTurn("chat", date, "250 ml invented fizzy water", read, settings.value, date.atTime(15, 0).atZone(zone))
        return db.drinkDao().all()
    }

    @Test fun `IR-15 DH-38 an On saved food with an mL portion adds one linked drink to the review`() = runBlocking {
        val drink = localFluidTurn(true, "ml", 250.0).single()
        val food = dao.entries(date.toString()).single()
        assertEquals(250.0, drink.volumeMl, 0.0)
        assertEquals(food.id, drink.foodEntryId)
        assertEquals(DRINK_PROPOSED, drink.status)
        assertEquals(food.proposal_message_id, drink.proposalMessageId)
    }

    @Test fun `IR-15 DH-38 DH-39 Off and Not set foods and a weight-only On food add no drink`() = runBlocking {
        assertTrue(localFluidTurn(false, "ml", 250.0).isEmpty())
        assertTrue(localFluidTurn(null, "ml", 250.0).isEmpty())
        assertTrue(localFluidTurn(true, "g", 40.0).isEmpty())
    }

    @Test fun `MP-65 MP-66 concurrent fixed plan review creates exactly one linked proposal and rolls back failure`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val meal = com.piyushdoorwar.ahaarly.core.chat.PlannedMeal("lunch", "Fixture meal", listOf(
            com.piyushdoorwar.ahaarly.core.chat.PlannedItem("Fixture dal", "1 bowl", 200.0, 12.0, 30.0, 4.0, 5.0, emptyList(), emptyList())))
        val key = planSlotKey("lunch", date.toString())
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_plan_link BEFORE INSERT ON chat_action WHEN NEW.type = 'plan_slot_response' BEGIN SELECT RAISE(ABORT, 'fixture failure'); END")
        assertTrue(runCatching { chat.addPlannedMeal("lunch", meal, settings.value, now) }.isFailure)
        assertTrue(dao.messages("day:$date").isEmpty())
        assertTrue(dao.entries(date.toString()).isEmpty())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_plan_link")
        val results = kotlinx.coroutines.coroutineScope {
            listOf(async { chat.addPlannedMeal("lunch", meal, settings.value, now) },
                async { chat.addPlannedMeal("lunch", meal, settings.value, now) }).map { it.await() }
        }
        val message = results.filterNotNull().single()
        assertEquals(listOf("user", "assistant"), dao.messages("day:$date").map { it.role })
        assertEquals(message, dao.slotLinks(key).single().message_id)
        assertEquals(message, dao.slotEntries(key).single().proposal_message_id)
        assertEquals(PlanMealState.PENDING, slotState("lunch", date.toString(), dao.slotLinks(key), dao.slotEntries(key)))
        assertTrue(db.backupDao().loggedFoodIds().isEmpty())
        assertNull(dao.message(message)?.ai_model)
    }

    @Test fun `BC-08 barcode scan creates a local chat proposal without confirming or writing health data`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val scanned = row().copy(name = "Invented oat drink", source = "barcode", proposal_message_id = null,
            eaten_at = time + 3_600_000)
        val proposal = chat.saveBarcodeProposal("chat", date, scanned, settings.value, now)
        val messages = dao.messages("chat")

        assertEquals(listOf("user", "assistant"), messages.map { it.role })
        assertEquals("Scanned barcode: Invented oat drink", messages.first().text)
        assertEquals("Scanned Invented oat drink. Review this item before saving.", messages.last().text)
        assertTrue(messages.last().isLocalBarcodeReply())
        assertFalse(messages.last().isQuickReply())
        assertFalse(messages.last().isReportableAiReply())
        assertNull(messages.last().ai_model)
        assertEquals(messages.last().id, proposal.proposal_message_id)
        assertEquals("barcode", dao.entry(proposal.id)?.source)
        assertEquals("proposed", dao.entry(proposal.id)?.status)
        assertTrue(messages.last().api_content.contains("2026-12-10"))
        assertTrue(messages.last().api_content.contains("13:00"))
        assertTrue(db.backupDao().loggedFoodIds().isEmpty())
        assertTrue(health.food.isEmpty())
        assertTrue(health.hydration.isEmpty())
        assertThrows(IllegalStateException::class.java) {
            runBlocking { chat.saveBarcodeProposal("chat", date, scanned, settings.value, now) }
        }
        assertEquals(2, dao.messages("chat").size)
    }

    @Test fun `MP-73 a Select food turn stores the user text, the local reply and one my_food proposal row with no Claude request`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val chosen = row().copy(name = "Invented dal", quantity = 1.0, unit = "bowl", source = "my_food",
            my_food_id = "food-1", proposal_message_id = null)
        val proposal = chat.saveChosenFood("chat", date, chosen, settings.value, now)
        val messages = dao.messages("chat")

        assertEquals(listOf("user", "assistant"), messages.map { it.role })
        assertEquals("1 bowl Invented dal", messages.first().text)
        assertEquals("From My Foods", messages.last().text)
        assertEquals("From My Foods", messages.last().localDoneLine())
        assertTrue(messages.last().isLocalProposalReply())
        assertFalse(messages.last().isReportableAiReply())
        assertNull(messages.last().ai_model)
        assertEquals(messages.last().id, proposal.proposal_message_id)
        assertEquals("my_food", dao.entry(proposal.id)?.source)
        assertEquals("proposed", dao.entry(proposal.id)?.status)
        assertTrue(db.backupDao().loggedFoodIds().isEmpty())
        assertTrue(health.food.isEmpty())

        val typed = row(id = "00000000-0000-4000-8000-000000000002").copy(name = "Invented poha", quantity = 2.0, unit = "plate", source = "manual",
            proposal_message_id = null)
        chat.saveChosenFood("chat", date, typed, settings.value, now)
        assertEquals("Entered by you", dao.messages("chat").last().text)
        assertEquals("Entered by you", dao.messages("chat").last().localDoneLine())
        assertEquals(4, dao.messages("chat").size)
    }

    @Test fun `DH-38 FU-04 a picked or copied saved drink that counts gets its linked drink`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val library = MyFoodRepository(db)
        library.save(com.piyushdoorwar.ahaarly.core.model.MyFood(
            name = "Invented milk drink", portion = 250.0, unit = "ml", counts_in_hydration = true,
            nutrients = mapOf("kcal" to 150.0, "protein_g" to 20.0, "carbs_g" to 12.0, "fat_g" to 2.0)))
        val id = library.snapshot().single().id
        val chosen = row().copy(name = "Invented milk drink", quantity = 250.0, unit = "ml", source = "my_food",
            my_food_id = id, proposal_message_id = null)
        val picked = chat.saveChosenFood("chat", date, chosen, settings.value, now)
        val drink = requireNotNull(db.drinkDao().linked(picked.id))
        assertEquals(250.0, drink.volumeMl, 0.0)
        assertEquals(picked.proposal_message_id, drink.proposalMessageId)

        // An older entry saved without a drink still gets one when copied.
        dao.insertEntries(listOf(chosen.copy(id = "00000000-0000-4000-8000-000000000009", status = "synced")))
        val message = requireNotNull(chat.logAgainMessage("chat", date, listOf("00000000-0000-4000-8000-000000000009"), emptyList(), now))
        val copy = dao.proposalEntries(message).single()
        assertEquals(250.0, requireNotNull(db.drinkDao().linked(copy.id)).volumeMl, 0.0)
    }

    @Test fun `DH-46 DH-47 DH-48 a sheet drink stores one drink and one local turn, once`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val water = DrinkEntry("00000000-0000-4000-8000-0000000000d1", date.toString(), time, 0, "Water", true, 250.0)
        // The + menu writes into the open chat; other entry points into the drink's default day chat.
        for ((index, open) in listOf("open-chat" to "open-chat", null to "day:$date").withIndex()) {
            val drink = water.copy(id = water.id.dropLast(1) + index)
            val turn: suspend (DrinkEntry) -> String =
                { chat.writeDrinkTurn(open.first, null, it, java.time.LocalTime.of(12, 0), now) }
            repeat(2) { drinks.save(drink, turn) }
            val messages = dao.messages(open.second)
            assertEquals(listOf("user", "assistant"), messages.map { it.role })
            assertEquals("250 mL Water at 12:00", messages.first().text)
            assertNull(messages.last().text)
            assertNull(messages.last().ai_model)
            assertTrue(messages.last().isDrinkTurnReply())
            assertFalse(messages.last().isReportableAiReply())
            assertEquals(messages.last().id, db.drinkDao().entry(drink.id)?.proposalMessageId)
            assertEquals(1, db.drinkDao().proposal(messages.last().id).size)
        }
        assertEquals(date.toString(), dao.conversation("day:$date")?.daily_date)
        assertEquals(2, db.drinkDao().all().size)
        assertEquals(2, db.backupDao().messages().count { it.isDrinkTurnReply() })
        val saved = requireNotNull(db.drinkDao().entry(water.id.dropLast(1) + 0))
        assertTrue("proposalMessageId" in com.piyushdoorwar.ahaarly.data.drive.drinkSyncRow(saved))
        drinks.delete(saved)
        assertEquals(2, dao.messages("open-chat").size)
    }

    @Test fun `DH-47 a turn that cannot be written stores neither the drink nor a message`() = runBlocking {
        val drink = DrinkEntry("00000000-0000-4000-8000-0000000000d2", date.toString(), time, 0, "Water", true, 250.0)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { drinks.save(drink, { error("no turn") }) }
        }
        assertTrue(db.drinkDao().all().isEmpty())
        assertEquals(0, health.hydration.size)
    }

    @Test fun `LR-05 catalog prefill creates only a local label proposal after explicit quantity`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = PhotoStore(context)
        val code = "00012345678905"
        val catalog = com.piyushdoorwar.ahaarly.core.model.MyFood(name = "Catalog snack", barcode = code,
            portion = 100.0, unit = "g", nutrients = mapOf("kcal" to 500.0, "protein_g" to 20.0,
                "carbs_g" to 50.0, "fat_g" to 20.0))
        val lookedUp = mutableListOf<String>()
        val chat = DayChatRepository(db, store, ClaudeService(context), HealthConnectGateway(context),
            lookupCatalogProduct = { lookedUp += it; catalog })
        val now = date.atTime(15, 0).atZone(zone)
        val photo = java.io.File.createTempFile("label-prefill", ".jpg", context.cacheDir)
        photo.writeText("fixture")
        val text = "Per 100 g\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g"
        val evidence = com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead(setOf(code), text,
            com.piyushdoorwar.ahaarly.core.barcode.LabelRules.read(text))
        val editor = chat.localLabelEditor("log this", evidence)!!
        assertEquals(listOf(code), lookedUp)
        assertEquals("Catalog snack", editor.name)
        assertEquals("", editor.amount)
        assertTrue(dao.entries(date.toString()).isEmpty())
        assertFalse(chat.reviewLocalLabel("chat", date, editor.name, "", listOf(photo), evidence,
            settings.value, now, "label-prefill-user"))
        assertTrue(photo.exists())
        assertTrue(chat.reviewLocalLabel("chat", date, editor.name, "25", listOf(photo), evidence,
            settings.value, now, "label-prefill-user"))
        val row = dao.entries(date.toString()).single()
        assertEquals("proposed", row.status)
        assertEquals("Catalog snack", row.name)
        assertEquals(25.0, row.kcal, 0.000001)
        assertEquals(null, row.my_food_id)
    }

    @Test fun `LR-05 LR-09 local label turn retains photo and creates review without AI or catalog share`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = PhotoStore(context)
        val chat = DayChatRepository(db, store, ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val photo = java.io.File.createTempFile("label-fixture", ".jpg", context.cacheDir)
        photo.writeText("fixture")
        val text = "Per 100 g\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g"
        val evidence = com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead(emptySet(), text,
            com.piyushdoorwar.ahaarly.core.barcode.LabelRules.read(text))
        assertTrue(chat.tryLocalLabelTurn("chat", date, "log 50 g of Example snack", listOf(photo),
            settings.value, now, "local-label-user") { evidence })
        val messages = dao.messages("chat")
        val food = dao.entries(date.toString()).single()
        assertEquals("proposed", food.status)
        assertEquals(50.0, food.kcal, 0.000001)
        assertEquals(2.5, food.protein_g, 0.000001)
        assertEquals(LOCAL_LABEL_REPLY, food.note)
        assertTrue(messages.last().isQuickReply())
        assertEquals("Read from label", messages.last().localDoneLine())
        assertFalse(messages.last().isReportableAiReply())
        assertTrue(messages.first().imagePaths().single().let { store.file(it).isFile })
        assertTrue(messages.first().apiImagePaths().isEmpty())
        assertFalse(photo.exists())
        assertTrue(dao.actionsForMessage(messages.last().id).isEmpty())
        assertTrue(health.food.isEmpty())
    }

    @Test fun `RSI-06 ambiguous photo start preserves staged photos and creates no turn or proposal`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = PhotoStore(context)
        val chat = DayChatRepository(db, store, ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val first = java.io.File.createTempFile("label-first", ".jpg", context.cacheDir).apply { writeText("fixture") }
        val second = java.io.File.createTempFile("label-second", ".jpg", context.cacheDir).apply { writeText("fixture") }
        val text = "Per 100 g\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g"
        val evidence = com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead(setOf("4006381333931"), text,
            com.piyushdoorwar.ahaarly.core.barcode.LabelRules.read(text))
        try {
            chat.startTurn("chat", date, "log these", listOf(first, second), now,
                labelReads = listOf(evidence, evidence.copy(barcodes = setOf("96385074"))))
            fail("Expected ambiguous product to be rejected")
        } catch (e: com.piyushdoorwar.ahaarly.core.chat.SkillRejected) {
            assertEquals("ambiguous_product", e.issues.single().code)
        }
        assertTrue(first.isFile && second.isFile)
        assertTrue(dao.messages("chat").isEmpty())
        assertTrue(dao.entries(date.toString()).isEmpty())
        assertTrue(health.food.isEmpty())
        first.delete()
        second.delete()
        Unit
    }

    private fun libraryFood() = MyFood(name = "Invented snack", brand = "Example", size = "100 g",
        portion = 100.0, unit = "g", nutrients = mapOf("kcal" to 100.0, "protein_g" to 5.0,
            "carbs_g" to 11.0, "fat_g" to 4.0), barcode = "01234567890128", source = MyFoodSource.LABEL_PHOTO)

    @Test fun `SC-12b reviewed food and catalog receipt commit together and recover once`() = runBlocking {
        val repo = MyFoodRepository(db)
        val food = MyFood(name = "Fixture crackers", brand = "Fixture", size = "100 g",
            barcode = "01234567890128", portion = 25.0, unit = "g", source = MyFoodSource.LABEL_PHOTO,
            nutrients = mapOf("kcal" to 100.0, "protein_g" to 2.0, "carbs_g" to 14.0, "fat_g" to 4.0))
        val draft = requireNotNull(CatalogDraftSubmission.fromSavedLabel(food, "0.15.0"))
        val review = ReviewedFoodSave("operation", "food-id", food, ownerId = "owner", catalogDraft = draft)
        assertEquals(ReviewedFoodSaveResult.COMMITTED, repo.saveReviewed(review))
        val receipt = requireNotNull(db.myFoodCatalog().get("food-id"))
        assertEquals("pending", receipt.state)
        assertEquals(draft, receipt.draft())
        assertEquals(ReviewedFoodSaveResult.RECONCILED, MyFoodRepository(db).saveReviewed(review))
        assertEquals(receipt, db.myFoodCatalog().get("food-id"))
        assertEquals(0, db.myFoodCatalog().finish("food-id", "stale-operation", "submitted"))
        assertEquals(1, db.myFoodCatalog().finish("food-id", "operation", "submitted"))
        assertEquals(0, db.myFoodCatalog().finish("food-id", "operation", "failed"))
        val saved = repo.snapshot().single()
        assertFalse(repo.queueReviewedProduct(saved, "owner", draft))
        repo.save(food.copy(name = "Changed"), saved.id)
        assertNull(db.myFoodCatalog().get(saved.id))
        repo.delete(saved.id)
        assertTrue(repo.snapshot().isEmpty())
    }

    @Test fun `SC-12b failed local save cannot create an upload receipt`() = runBlocking {
        val repo = MyFoodRepository(db)
        val food = MyFood(name = "Fixture crackers", brand = "Fixture", size = "100 g",
            barcode = "01234567890128", portion = 25.0, unit = "g", source = MyFoodSource.LABEL_PHOTO,
            nutrients = mapOf("kcal" to 100.0, "protein_g" to 2.0, "carbs_g" to 14.0, "fat_g" to 4.0))
        val draft = requireNotNull(CatalogDraftSubmission.fromSavedLabel(food, "0.15.0"))
        repo.save(food, "existing")
        try {
            repo.saveReviewed(ReviewedFoodSave("operation", "duplicate", food, ownerId = "owner", catalogDraft = draft))
            fail("Duplicate barcode must roll back")
        } catch (_: IllegalArgumentException) { }
        assertNull(db.myFoodCatalog().get("duplicate"))
        assertTrue(repo.queueReviewedProduct(repo.snapshot().single(), "owner", draft))
        db.myFoodCatalog().cancelPending()
        assertEquals("not_shared", db.myFoodCatalog().get("existing")?.state)
        assertEquals(0, db.myFoodCatalog().finish("existing", requireNotNull(db.myFoodCatalog().get("existing")).operationId, "submitted"))
    }

    @Test fun `RSI-06 engineering fixture rolls back review when catalog evidence conflicts`() = runBlocking {
        val repo = MyFoodRepository(db)
        val food = libraryFood()
        val draft = requireNotNull(CatalogDraftSubmission.fromSavedLabel(food, "0.15.0"))
        val message = requireNotNull(proposal().proposal_message_id)
        dao.insertAction(ChatActionRow("source-action", message, "save_food", "{}", "ready"))
        val review = ReviewedFoodSave("operation", "reviewed-id", food.copy(name = "Different fixture"),
            ownerId = "owner", sourceAction = "source-action", catalogDraft = draft)
        try {
            repo.saveReviewed(review)
            fail("Expected mismatched catalog evidence to roll back")
        } catch (_: IllegalStateException) { }
        assertEquals("ready", dao.action("source-action")?.state)
        assertTrue(repo.snapshot().isEmpty())
        assertNull(db.myFoodCatalog().get("reviewed-id"))
        val corrected = review.copy(food = food)
        assertEquals(ReviewedFoodSaveResult.COMMITTED, repo.saveReviewed(corrected))
        assertEquals(ReviewedFoodSaveResult.RECONCILED, repo.saveReviewed(corrected))
        assertEquals(1, repo.snapshot().size)
        assertEquals("confirmed", dao.action("source-action")?.state)
        assertEquals("pending", db.myFoodCatalog().get("reviewed-id")?.state)
    }

    @Test fun `RSI-05 MF-17 interrupted create reconciles the exact food without writing twice`() = runBlocking {
        val repo = MyFoodRepository(db)
        val food = libraryFood().copy(barcode = null)
        val review = ReviewedFoodSave("operation", "reviewed-id", food)
        assertEquals(ReviewedFoodSaveState.READY, repo.inspectReviewed(review))
        assertEquals(ReviewedFoodSaveResult.COMMITTED, repo.saveReviewed(review))
        val originalRow = dao.foods().single()
        val reopened = MyFoodRepository(db)
        assertEquals(ReviewedFoodSaveResult.RECONCILED, reopened.saveReviewed(review))
        assertEquals(originalRow, dao.foods().single())
        assertEquals(ReviewedFoodSaveResult.CONFLICT, reopened.saveReviewed(review.copy(food = food.copy(name = "Different"))))
        assertEquals(originalRow, dao.foods().single())
    }

    @Test fun `RSI-05 MF-17 edit recovery cannot overwrite a changed or removed target`() = runBlocking {
        val repo = MyFoodRepository(db)
        val original = libraryFood()
        repo.save(original, "existing")
        val review = ReviewedFoodSave("operation", "existing", original.copy(name = "Reviewed name"), original)
        assertEquals(ReviewedFoodSaveResult.COMMITTED, repo.saveReviewed(review))
        assertEquals(ReviewedFoodSaveResult.RECONCILED, repo.saveReviewed(review))
        repo.save(original.copy(name = "Newer name"), "existing")
        assertEquals(ReviewedFoodSaveResult.CONFLICT, repo.saveReviewed(review))
        assertEquals("Newer name", repo.snapshot().single().food.name)
        repo.delete("existing")
        assertEquals(ReviewedFoodSaveResult.CONFLICT, repo.saveReviewed(review))
        assertTrue(repo.snapshot().isEmpty())
    }

    @Test fun `RSI-05 MF-17 source action and local save are one transaction with barcode guard`() = runBlocking {
        val repo = MyFoodRepository(db)
        val food = libraryFood()
        repo.save(food, "existing")
        val message = requireNotNull(proposal().proposal_message_id)
        dao.insertAction(ChatActionRow("source-action", message, "save_food", "{}", "ready"))
        val review = ReviewedFoodSave("operation", "reviewed-id", food, sourceAction = "source-action")
        try { repo.saveReviewed(review); fail("Expected duplicate barcode rejection") }
        catch (_: IllegalArgumentException) { }
        assertEquals("ready", dao.action("source-action")?.state)
        assertEquals(1, repo.snapshot().size)
        val corrected = review.copy(food = food.copy(barcode = null))
        assertEquals(ReviewedFoodSaveResult.COMMITTED, repo.saveReviewed(corrected))
        assertEquals("confirmed", dao.action("source-action")?.state)
        assertEquals(ReviewedFoodSaveResult.RECONCILED, repo.saveReviewed(corrected))
        assertEquals(2, repo.snapshot().size)
        repo.delete("reviewed-id")
        assertEquals(ReviewedFoodSaveResult.CONFLICT, repo.saveReviewed(corrected))
        assertEquals(1, repo.snapshot().size)
    }

    @Test fun `RL-28 MyFoodRepository rejects duplicate barcodes and stale card edits`() = runBlocking {
        val repo = MyFoodRepository(db)
        repo.save(libraryFood())
        val first = repo.snapshot().single()
        try {
            repo.save(libraryFood().copy(name = "Duplicate"))
            fail("Expected duplicate barcode rejection")
        } catch (_: IllegalArgumentException) { }
        assertEquals(listOf(first), repo.snapshot())
        assertEquals(SavedFoodEditResult.COMMITTED, repo.editFromCard(first, first.food.copy(name = "Updated snack")))
        assertEquals(SavedFoodEditResult.ALREADY_MATCHES, repo.editFromCard(first, first.food.copy(name = "Updated snack")))
        assertEquals(SavedFoodEditResult.CONFLICT, repo.editFromCard(first, first.food.copy(name = "Stale edit")))
        assertEquals(first.id, repo.snapshot().single().id)
        assertEquals("Updated snack", repo.snapshot().single().food.name)
    }

    @Test fun `RSI-05 MF-17 durable targeted review reconciles after reopen without catalog replay`() = runBlocking {
        val repo = MyFoodRepository(db)
        val original = libraryFood().copy(barcode = null, portion = 1.0, unit = "serving")
        repo.save(original, "target")
        val dir = java.nio.file.Files.createTempDirectory("targeted-review").toFile()
        try {
            fun store() = com.piyushdoorwar.ahaarly.data.prefs.FoodSessionStore(dir)
            val desired = original.copy(barcode = requireNotNull(libraryFood().barcode))
            val review = ReviewedFoodSave("targeted-op", "target", desired, original,
                ownerId = "owner", targetedEdit = true)
            store().saveReviewedSave(review)
            assertEquals(review, store().loadReviewedSave())
            assertEquals(ReviewedFoodSaveResult.COMMITTED, repo.saveReviewed(review))
            val row = dao.foods().single()
            val recovery = TargetedFoodEditRecovery(MyFoodRepository(db), store()) { "owner" }
            assertEquals(SavedFoodEditResult.ALREADY_MATCHES,
                recovery.barcode(com.piyushdoorwar.ahaarly.core.model.FoodReference("target", original), requireNotNull(desired.barcode)))
            assertEquals(row, dao.foods().single())
            assertNull(store().loadReviewedSave())
            assertNull(db.myFoodCatalog().get("target"))
            store().saveReviewedSave(review)
            assertEquals(SavedFoodEditResult.CONFLICT, TargetedFoodEditRecovery(repo, store()) { "other" }
                .card(com.piyushdoorwar.ahaarly.core.model.FoodReference("target", original), desired))
            assertEquals(review, store().loadReviewedSave())
            repo.save(desired.copy(name = "Newer"), "target")
            assertEquals(ReviewedFoodSaveResult.CONFLICT, repo.saveReviewed(review))
            repo.delete("target")
            assertEquals(ReviewedFoodSaveResult.CONFLICT, repo.saveReviewed(review))
            assertTrue(repo.snapshot().isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test fun `RSI-05 targeted recovery preserves other reviews and rejects duplicate barcode`() = runBlocking {
        val repo = MyFoodRepository(db)
        val original = libraryFood().copy(barcode = null, portion = 1.0, unit = "serving")
        repo.save(original, "target")
        repo.save(libraryFood(), "other")
        val ref = com.piyushdoorwar.ahaarly.core.model.FoodReference("target", original)
        val dir = java.nio.file.Files.createTempDirectory("targeted-conflict").toFile()
        try {
            val store = com.piyushdoorwar.ahaarly.data.prefs.FoodSessionStore(dir)
            val other = ReviewedFoodSave("other-op", "new", original, ownerId = "owner")
            store.saveReviewedSave(other)
            val recovery = TargetedFoodEditRecovery(repo, store) { "owner" }
            assertEquals(SavedFoodEditResult.CONFLICT, recovery.card(ref, original.copy(name = "Edited")))
            assertEquals(other, store.loadReviewedSave())
            store.saveReviewedSave(null)
            assertEquals(SavedFoodEditResult.CONFLICT, recovery.barcode(ref, requireNotNull(libraryFood().barcode)))
            assertEquals(original, repo.snapshot().single { it.id == "target" }.food)
            assertNotNull(store.loadReviewedSave())
            store.saveReviewedSave(null)
            val measure = com.piyushdoorwar.ahaarly.core.model.ServingMeasure.WEIGHT
            val revised = original.copy(equivalent_amount = 25.0, equivalent_unit = "g")
            assertEquals(SavedFoodEditResult.COMMITTED, recovery.equivalent(ref, revised, measure))
            assertEquals(revised, repo.snapshot().single { it.id == "target" }.food)
            assertNull(store.loadReviewedSave())
        } finally { dir.deleteRecursively() }
    }

    @Test fun `RSI-05 targeted saved food edits converge without replay or overwriting stale state`() = runBlocking {
        val repo = MyFoodRepository(db)
        val food = libraryFood().copy(barcode = null, portion = 1.0, unit = "serving")
        repo.save(food, "target")
        val original = repo.snapshot().single()
        val code = requireNotNull(libraryFood().barcode)
        assertEquals(SavedFoodEditResult.COMMITTED, repo.attachBarcode(original, code))
        assertEquals(SavedFoodEditResult.ALREADY_MATCHES, MyFoodRepository(db).attachBarcode(original, code))
        val attached = repo.snapshot().single()
        assertEquals(food.copy(barcode = code), attached.food)
        val desired = attached.food.copy(equivalent_amount = 25.0, equivalent_unit = "g")
        val measure = com.piyushdoorwar.ahaarly.core.model.ServingMeasure.WEIGHT
        assertEquals(SavedFoodEditResult.COMMITTED, repo.saveEquivalent(attached, desired, measure))
        assertEquals(SavedFoodEditResult.ALREADY_MATCHES, MyFoodRepository(db).saveEquivalent(attached, desired, measure))
        assertEquals(SavedFoodEditResult.CONFLICT, repo.attachBarcode(original, code))
        assertEquals(SavedFoodEditResult.CONFLICT, repo.saveEquivalent(attached, desired.copy(equivalent_amount = 30.0), measure))
        assertEquals(desired, repo.snapshot().single().food)
        repo.save(food.copy(name = "Other"), "other")
        val other = repo.snapshot().single { it.id == "other" }
        assertEquals(SavedFoodEditResult.CONFLICT, repo.attachBarcode(other, code))
        assertEquals(other, repo.snapshot().single { it.id == "other" })
        repo.delete("target")
        assertEquals(SavedFoodEditResult.CONFLICT, repo.saveEquivalent(attached, desired, measure))
        assertEquals(SavedFoodEditResult.CONFLICT, repo.editFromCard(attached, desired))
        assertEquals(listOf(other), repo.snapshot())
    }

    @Test fun `RL-28 PK-07 PK-09 packaged approval creates one library item and undo preserves the logged food`() = runBlocking {
        val repo = PackagedSaveRepository(db)
        val proposed = proposal()
        dao.insertAction(packagedSaveAction(proposed.id, requireNotNull(proposed.proposal_message_id),
            PackagedSave(libraryFood(), emptyList())))
        val approval = EntrySyncRepository(dao, health, settings, drinks, repo::approve)
        assertTrue(approval.approve(listOf(proposed), emptyList(), zone, { false }))
        val logged = requireNotNull(dao.entry(proposed.id))
        assertNotNull(logged.my_food_id)
        assertEquals(1, dao.foods().size)
        assertEquals("created", dao.action(packagedSaveId(proposed.id))?.state)
        assertFalse(approval.approve(listOf(proposed), emptyList(), zone, { false }))
        assertEquals(1, dao.foods().size)
        repo.undo(proposed.id)
        assertEquals(logged.copy(my_food_id = null), dao.entry(proposed.id))
        assertTrue(dao.foods().isEmpty())
        assertEquals("undone", dao.action(packagedSaveId(proposed.id))?.state)
        assertEquals(1, health.writes)
    }

    @Test fun `LT-12a a confirmed web food is saved and queued only while sharing is on`() = runBlocking {
        val found = WebFood("Invented cookie", "Example", "100 g", "g",
            mapOf("kcal" to 450.0, "protein_g" to 6.0, "carbs_g" to 60.0, "fat_g" to 20.0), "", "https://brand.test/cookie")
        val capture = requireNotNull(PackagedSave.fromWeb(found, null))
        val repo = PackagedSaveRepository(db, settings, "1.0.0")
        settings.value = settings.value.copy(account = SignedInAccount("owner", "user@example.test", "Test user"))
        val proposed = proposal()
        dao.insertAction(packagedSaveAction(proposed.id, requireNotNull(proposed.proposal_message_id), capture))
        // No barcode yet: the food stays in My Foods and nothing is queued, until one is added.
        assertTrue(repo.attachBarcode(proposed.id, "08901234567890"))
        assertFalse(repo.attachBarcode(proposed.id, "08901234567890"))
        assertTrue(EntrySyncRepository(dao, health, settings, drinks, repo::approve)
            .approve(listOf(proposed), emptyList(), zone, { false }))
        assertEquals("created", dao.action(packagedSaveId(proposed.id))?.state)
        val draft = requireNotNull(dao.action(packagedShareId(proposed.id))?.packagedShare()).draft
        assertEquals("web_search", draft.source)
        assertEquals("chat", draft.capture)
        assertEquals(false, draft.barcodeOnPage)
        assertEquals("https://brand.test/cookie", draft.sourceUrl)
    }

    @Test fun `LT-12a a web food without a barcode or with sharing off queues no draft`() = runBlocking {
        val found = WebFood("Invented cookie", "Example", "100 g", "g",
            mapOf("kcal" to 450.0, "protein_g" to 6.0, "carbs_g" to 60.0, "fat_g" to 20.0),
            "8901234567894", "https://brand.test/cookie")
        settings.value = settings.value.copy(account = SignedInAccount("owner", "user@example.test", "Test user"),
            shareCatalogProducts = false)
        val repo = PackagedSaveRepository(db, settings, "1.0.0")
        val proposed = proposal()
        dao.insertAction(packagedSaveAction(proposed.id, requireNotNull(proposed.proposal_message_id),
            requireNotNull(PackagedSave.fromWeb(found, null))))
        assertTrue(EntrySyncRepository(dao, health, settings, drinks, repo::approve)
            .approve(listOf(proposed), emptyList(), zone, { false }))
        assertEquals("created", dao.action(packagedSaveId(proposed.id))?.state)
        assertNull(dao.action(packagedShareId(proposed.id)))
    }

    @Test fun `LT-16 a new message of mine closes a waiting search card for good`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val first = chat.startTurn("day:$date", date, "Invented puffs", emptyList(), now)
        dao.insertAction(ChatActionRow("web_search:$first", first, "web_search", """{"query":"Invented puffs"}"""))
        val second = chat.startTurn("day:$date", date, "never mind", emptyList(), now.plusMinutes(1))
        assertEquals("dismissed", dao.action("web_search:$first")?.state)
        chat.discardUnanswered("day:$date", second)
        assertEquals("dismissed", dao.action("web_search:$first")?.state)
    }

    @Test fun `FR-07 the unanswered message stays until the corrected one is stored, and only it goes`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(context), HealthConnectGateway(context))
        val now = date.atTime(15, 0).atZone(zone)
        val failed = chat.startTurn("day:$date", date, "Invented puffs, 20 g", emptyList(), now)
        chat.stopTurn(failed, "")
        val corrected = chat.startTurn("day:$date", date, "Invented puffs, 30 g", emptyList(), now.plusMinutes(1))
        assertEquals("Invented puffs, 20 g", dao.message(failed)?.text)
        chat.discardUnanswered("day:$date", failed)
        assertNull(dao.message(failed))
        assertEquals("Invented puffs, 30 g", dao.message(corrected)?.text)
    }

    private fun recentDrink(): DrinkEntry {
        val instant = Instant.now().minusSeconds(60)
        return DrinkEntry("00000000-0000-4000-8000-000000000009",
            DayBoundary.dayOf(instant, zone).toString(), instant.toEpochMilli(), 0, "Invented water",
            true, 250.0)
    }

    @Test fun `RSI-03 DH-16 hydration audit separates unobserved initial write and reconciled retry`() = runBlocking {
        val audits = mutableListOf<com.piyushdoorwar.ahaarly.core.telemetry.WriteAuditSummary>()
        val audited = DrinkRepository(db, health, settings, startWriteAudit = { { audits += it } })
        val drink = recentDrink()
        settings.value = settings.value.copy(dashboardSources = setOf(DashboardSource.HYDRATION))
        health.enableHydrationRead(drink)
        health.failAfterDrinkWrite = true
        audited.save(drink)
        assertEquals(0, health.drinkReads)
        assertEquals(1, audits.single().unobserved)
        assertEquals("hydration_sync", audits.single().source)
        health.failAfterDrinkWrite = false
        audited.retry(drink.id)
        assertEquals(1, health.drinkReads)
        assertEquals(1, health.drinkWrites)
        assertEquals(1, audits.last().reconciled)
        assertEquals(0, audits.last().duplicates)
        // The fake returns a manual record with no persisted provider ID.
        assertEquals(1, audits.last().unobserved)
        assertEquals(DRINK_SYNCED, db.drinkDao().entry(drink.id)?.status)
    }

    @Test fun `RSI-03 DH-16 conflict and revoked hydration reads have separate audit outcomes`() = runBlocking {
        val audits = mutableListOf<com.piyushdoorwar.ahaarly.core.telemetry.WriteAuditSummary>()
        val audited = DrinkRepository(db, health, settings, startWriteAudit = { { audits += it } })
        val drink = recentDrink()
        settings.value = settings.value.copy(dashboardSources = setOf(DashboardSource.HYDRATION))
        health.enableHydrationRead(drink)
        health.failAfterDrinkWrite = true
        audited.save(drink)
        health.failAfterDrinkWrite = false
        health.hydration[drink.id] = drink.copy(volumeMl = 350.0)
        audited.retry(drink.id)
        assertEquals(1, audits.last().conflicts)
        assertEquals(0, audits.last().reconciled)
        assertEquals(1, health.drinkWrites)
        health.hydrationRead = false
        audited.retry(drink.id)
        assertEquals(1, health.drinkReads)
        assertEquals(2, health.drinkWrites)
        assertEquals(1, audits.last().unobserved)
        assertEquals(0, audits.last().conflicts)
    }

    @Test fun `RSI-05 DH-16 lost drink response reconciles without a second write`() = runBlocking {
        val drink = recentDrink()
        settings.value = settings.value.copy(dashboardSources = setOf(DashboardSource.HYDRATION))
        health.enableHydrationRead(drink)
        health.failAfterDrinkWrite = true
        drinks.save(drink)
        assertEquals(DRINK_PENDING, db.drinkDao().entry(drink.id)?.status)
        assertEquals(0, health.drinkReads)
        health.failAfterDrinkWrite = false
        drinks.retry(drink.id)
        assertEquals(DRINK_SYNCED, db.drinkDao().entry(drink.id)?.status)
        assertNull(db.drinkDao().entry(drink.id)?.syncError)
        assertEquals(1, health.drinkWrites)
        assertEquals(1, health.drinkReads)
    }

    @Test fun `RSI-05 DH-16 conflicting hydration receipt never claims success or rewrites`() = runBlocking {
        val drink = recentDrink()
        settings.value = settings.value.copy(dashboardSources = setOf(DashboardSource.HYDRATION))
        health.enableHydrationRead(drink)
        health.failAfterDrinkWrite = true
        drinks.save(drink)
        health.failAfterDrinkWrite = false
        health.hydration[drink.id] = drink.copy(volumeMl = 350.0)
        drinks.retry(drink.id)
        assertEquals(DRINK_PENDING, db.drinkDao().entry(drink.id)?.status)
        assertEquals("Conflicting Health Connect record; review before retrying", db.drinkDao().entry(drink.id)?.syncError)
        assertEquals(1, health.drinkWrites)
        health.hydration[drink.id] = drink.copy(syncVersion = drink.syncVersion + 1)
        drinks.retry(drink.id)
        assertEquals(DRINK_PENDING, db.drinkDao().entry(drink.id)?.status)
        assertEquals(1, health.drinkWrites)
    }

    @Test fun `RSI-05 DH-16 disabled hydration reads retain same identity retry`() = runBlocking {
        val drink = recentDrink()
        health.enableHydrationRead(drink)
        health.failAfterDrinkWrite = true
        drinks.save(drink)
        health.failAfterDrinkWrite = false
        drinks.retry(drink.id)
        assertEquals(0, health.drinkReads)
        assertEquals(2, health.drinkWrites)
        assertEquals(DRINK_SYNCED, db.drinkDao().entry(drink.id)?.status)
        assertEquals(setOf(drink.id), health.hydration.keys)
    }

    @Test fun `RSI-05 DH-16 unavailable or older receipt replays the reviewed version`() = runBlocking {
        val drink = recentDrink().copy(syncVersion = 2)
        settings.value = settings.value.copy(dashboardSources = setOf(DashboardSource.HYDRATION))
        health.enableHydrationRead(drink)
        health.failDrink = true
        drinks.save(drink)
        health.failDrink = false
        health.hydration[drink.id] = drink.copy(syncVersion = 1)
        drinks.retry(drink.id)
        assertEquals(DRINK_SYNCED, db.drinkDao().entry(drink.id)?.status)
        assertEquals(2L, health.hydration[drink.id]?.syncVersion)
        assertEquals(2, health.drinkWrites)
        assertEquals(1, health.drinkReads)
    }

    private class FakeHealth : HealthSyncGateway {
        override val writePermission = "nutrition-write"
        override val readPermission = "nutrition-read"
        override val hydrationWritePermission = "hydration-write"
        override val hydrationReadPermission = "hydration-read"
        override var ownPackageName = "com.example.fixture"
        var nutritionRead = false
        var hydrationRead = false
        fun enableHydrationRead(drink: DrinkEntry) {
            hydrationRead = true
            ownPackageName = hydrationRecord(drink).metadata.dataOrigin.packageName
        }
        fun enableNutritionRead() {
            nutritionRead = true
            ownPackageName = NutritionRecordMapper.toRecord(food.values.first()).metadata.dataOrigin.packageName
        }
        override fun availability() = HealthConnectGateway.Availability.AVAILABLE
        override suspend fun grantedPermissions() = buildSet {
            add(writePermission)
            add(hydrationWritePermission)
            if (nutritionRead) add(readPermission)
            if (hydrationRead) add(hydrationReadPermission)
        }
        override suspend fun hasWritePermission() = true
        val food = linkedMapOf<String, FoodItem>()
        val hydration = linkedMapOf<String, DrinkEntry>()
        val deletes = mutableListOf<String>()
        var writes = 0
        var drinkWrites = 0
        var drinkReads = 0
        var failAfterDrinkWrite = false
        var failWrite = false
        var failAfterWrite = false
        var cancelAfterWrite = false
        var failDelete = false
        var failDrink = false
        var failDrinkDelete = false
        var beforeDelete: suspend (String) -> Unit = {}
        override suspend fun write(items: List<FoodItem>): List<String> {
            writes++
            if (failWrite) error("Invented write failure")
            for (item in items) if (item.hcVersion >= (food[item.id]?.hcVersion ?: 0L)) food[item.id] = item
            if (cancelAfterWrite) throw CancellationException("Invented interruption after write")
            if (failAfterWrite) error("Invented lost response after write")
            return items.map { "record-${it.id}" }
        }
        override suspend fun delete(clientId: String) {
            deletes += clientId
            beforeDelete(clientId)
            if (failDelete) error("Invented delete failure")
            food.remove(clientId)
        }
        override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> =
            food.values.filter { it.eatenAt >= start && it.eatenAt < end }.map(NutritionRecordMapper::toRecord)
        override suspend fun readHydration(start: Instant, end: Instant): List<HydrationRecord> {
            drinkReads++
            return hydration.values.filter {
                val instant = Instant.ofEpochMilli(it.consumedAt)
                instant >= start && instant < end
            }.map(::hydrationRecord)
        }
        override suspend fun writeDrink(drink: DrinkEntry) {
            drinkWrites++
            if (failDrink) error("Invented hydration failure")
            if (drink.syncVersion >= (hydration[drink.id]?.syncVersion ?: 0L)) hydration[drink.id] = drink
            if (failAfterDrinkWrite) error("Invented lost hydration response after write")
        }
        override suspend fun deleteDrink(id: String) {
            if (failDrinkDelete) error("Invented hydration deletion failure")
            hydration.remove(id)
        }
    }
}
