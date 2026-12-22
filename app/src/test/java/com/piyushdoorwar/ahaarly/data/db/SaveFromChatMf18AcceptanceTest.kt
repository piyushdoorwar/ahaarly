package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.barcode.CaptureQuestions
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.barcode.SaveFromChat
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.proposal.LabelNutrient
import com.piyushdoorwar.ahaarly.core.proposal.ProposalLabel
import com.piyushdoorwar.ahaarly.ui.foods.ChatPhotoTurn
import com.piyushdoorwar.ahaarly.ui.foods.chatPhotoRecord
import com.piyushdoorwar.ahaarly.ui.foods.loggedFoodSeed
import com.piyushdoorwar.ahaarly.ui.foods.prompt
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Black-box acceptance tests for spec 13 MF-18, written from the spec. All foods are invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class SaveFromChatMf18AcceptanceTest {
    private lateinit var db: AhaarlyDatabase
    private lateinit var dao: DayDao
    private lateinit var repo: PackagedSaveRepository
    private lateinit var foods: MyFoodRepository
    private var n = 0

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
        dao = db.dayDao()
        repo = PackagedSaveRepository(db)
        foods = MyFoodRepository(db)
    }

    @After fun close() { db.close() }

    private val macros = listOf("kcal" to 400.0, "protein_g" to 8.0, "carbs_g" to 70.0, "fat_g" to 10.0)
    private fun per100(values: List<Pair<String, Double>> = macros) = values.map { LabelNutrient(it.first, it.second) }
    private val full = ProposalLabel(name = "Zorblat puffs", brand = "Example Snacks", pack_size = "60 g",
        serving_size = "30 g", basis = "g", per_100 = per100())
    private fun capture(label: ProposalLabel = full, barcode: String? = null, reader: String = "claude_image") =
        PackagedSave.fromLabel(label, barcode, reader)

    private suspend fun entry(capture: PackagedSave?, quantity: Double = 45.0, date: String = "2026-12-20",
        status: String = "synced"): FoodEntry {
        val id = "00000000-0000-4000-8000-%012d".format(++n)
        val row = FoodEntry(id = id, date = date, eaten_at = 1, eaten_at_offset = 0, meal_type = "snack",
            name = "Zorblat puffs", brand = null, quantity = quantity, unit = "g", kcal = 4 * quantity,
            protein_g = .08 * quantity, carbs_g = .7 * quantity, fat_g = .1 * quantity, fiber_g = null,
            nutrients = "{}", confidence = "high", note = null, proposal_message_id = "m$n",
            created_at = 1, updated_at = 1, status = status)
        dao.insert(ChatMessage("m$n", row.date, "assistant", "Read from the label", api_content = "[]",
            created_at = 1, chat_id = "chat"))
        dao.insertEntries(listOf(row))
        capture?.let { dao.insertAction(packagedSaveAction(row.id, "m$n", it)) }
        return row
    }

    private suspend fun gapOffer(capture: PackagedSave): Pair<FoodEntry, MyFood> {
        val row = entry(capture)
        val offer = repo.offer(row.id)
        assertEquals(SaveFromChat.GAP_EDITOR, offer.route)
        return row to requireNotNull(offer.food) { "gap editor without a draft" }
    }

    private fun gaps(food: MyFood) = CaptureQuestions.gaps(food, includeBarcode = false).map { it.key }

    // ---- label facts with missing fields ----

    @Test fun `MF-18 a complete unsaved label prefills every field from the chat with no gap`() = runBlocking {
        val (_, food) = gapOffer(capture())
        assertEquals("Zorblat puffs", food.name)
        assertEquals("Example Snacks", food.brand)
        assertEquals("60 g", food.size)
        assertEquals(30.0, food.equivalent_amount ?: food.portion)
        assertEquals(120.0, food.nutrients.getValue("kcal"), 1e-9)
        assertEquals(2.4, food.nutrients.getValue("protein_g"), 1e-9)
        assertEquals(MyFoodSource.LABEL_PHOTO, food.source)
        assertEquals(emptyList<String>(), gaps(food))
    }

    @Test fun `MF-18 PK-10 each missing identity field alone is the only gap and blocks save until filled`() = runBlocking {
        val cases = listOf(full.copy(name = null), full.copy(brand = null), full.copy(pack_size = null))
        for (label in cases) {
            val (row, food) = gapOffer(capture(label))
            assertEquals("gaps for $label", 1, gaps(food).size)
            assertEquals(RequestedSave.REJECTED, repo.saveRequested(row.id, food))
            assertTrue(foods.snapshot().isEmpty())
        }
    }

    @Test fun `MF-18 PK-10 a missing required nutrient stays unknown, not zero`() = runBlocking {
        for ((missing, _) in macros) {
            val (row, food) = gapOffer(capture(full.copy(per_100 = per100(macros.filter { it.first != missing }))))
            assertNull("$missing was invented", food.nutrients[missing])
            assertEquals(3, macros.count { food.nutrients[it.first] != null })
            assertEquals(RequestedSave.REJECTED, repo.saveRequested(row.id, food))
        }
        assertTrue(foods.snapshot().isEmpty())
    }

    @Test fun `MF-18 a label with identity but no nutrient table still opens the gap editor`() = runBlocking {
        for (label in listOf(full.copy(per_100 = null), full.copy(per_100 = emptyList()))) {
            val (_, food) = gapOffer(capture(label))
            assertEquals("Zorblat puffs", food.name)
            assertEquals("Example Snacks", food.brand)
            assertTrue(macros.none { food.nutrients[it.first] != null })
        }
    }

    @Test fun `MF-18 an almost empty label object opens the gap editor and saves once every field is typed`() = runBlocking {
        val (row, food) = gapOffer(capture(ProposalLabel()))
        assertNull(food.brand); assertNull(food.size); assertTrue(food.nutrients.isEmpty())
        val typed = food.copy(name = "Quibble bar", brand = "Example", size = "40 g", portion = 1.0, unit = "pack",
            equivalent_amount = 40.0, equivalent_unit = "g",
            nutrients = mapOf("kcal" to 160.0, "protein_g" to 3.0, "carbs_g" to 25.0, "fat_g" to 5.0))
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, typed))
    }

    @Test fun `MF-18 printed zeros are kept and optional nutrients are scaled`() = runBlocking {
        val (_, food) = gapOffer(capture(full.copy(brand = null, per_100 = per100(listOf("kcal" to 40.0,
            "protein_g" to 0.0, "carbs_g" to 10.0, "fat_g" to 0.0, "sodium" to 200.0)))))
        assertEquals(0.0, food.nutrients.getValue("protein_g"), 0.0)
        assertEquals(0.0, food.nutrients.getValue("fat_g"), 0.0)
        assertEquals(60.0, food.nutrients.getValue("sodium"), 1e-9)
        assertNull(food.nutrients["fiber_g"])
    }

    @Test fun `MF-18 a liquid label with no serving or pack size uses 100 ml`() = runBlocking {
        val (_, food) = gapOffer(capture(full.copy(basis = "ml", serving_size = null, pack_size = null)))
        assertEquals(400.0, food.nutrients.getValue("kcal"), 1e-9)
        assertTrue("$food", (food.unit.equals("ml", true) && food.portion == 100.0) ||
            (food.equivalent_unit.equals("ml", true) && food.equivalent_amount == 100.0))
    }

    @Test fun `MF-18 text and on-device OCR readings are label reads too`() = runBlocking {
        for (reader in listOf("claude_text", "claude_image", "ocr_rules")) {
            val row = entry(capture(full.copy(brand = null), reader = reader))
            assertEquals(reader, SaveFromChat.GAP_EDITOR, repo.offer(row.id).route)
        }
    }

    @Test fun `MF-18 the decoded barcode is carried into the draft`() = runBlocking {
        val (_, food) = gapOffer(capture(full.copy(brand = null), barcode = "08901234567890"))
        assertEquals("08901234567890", food.barcode) // BC-02 canonical form
    }

    @Test fun `MF-18 the draft is the label reference whatever amount was eaten and however old the entry is`() = runBlocking {
        for (quantity in listOf(0.5, 30.0, 5000.0)) {
            val row = entry(capture(), quantity = quantity, date = "2025-01-01")
            assertEquals(120.0, repo.offer(row.id).food!!.nutrients.getValue("kcal"), 1e-9)
        }
    }

    @Test fun `MF-18 opening the offer writes nothing and leaves the stored turn untouched`() = runBlocking {
        val row = entry(capture())
        val before = dao.entry(row.id)
        repeat(3) { repo.offer(row.id) }
        assertEquals(before, dao.entry(row.id))
        assertTrue(foods.snapshot().isEmpty())
    }

    @Test fun `MF-18 an entry that no longer exists saves nothing`() = runBlocking {
        val offer = runCatching { repo.offer("00000000-0000-4000-8000-999999999999") }.getOrNull()
        assertNull(offer?.food)
        assertTrue(foods.snapshot().isEmpty())
    }

    // ---- matching saved foods (PK-09) ----

    private suspend fun stored(id: String, barcode: String? = null, kcal: Double? = null, name: String = "Zorblat puffs",
        brand: String = "Example Snacks", size: String = "60 g") {
        val base = capture(full.copy(name = name, brand = brand, pack_size = size), barcode).food
        foods.save(if (kcal == null) base else base.copy(nutrients = base.nutrients + ("kcal" to kcal)), id)
    }

    @Test fun `MF-18 PK-09 one identical saved food is linked and no second food is made`() = runBlocking {
        stored("one")
        val (row, food) = gapOffer(capture(full.copy(name = "  ZORBLAT   Puffs ")))
        assertEquals(RequestedSave.MATCHED, repo.saveRequested(row.id, food))
        assertEquals(1, foods.snapshot().size)
        assertEquals("one", dao.entry(row.id)?.my_food_id)
        assertEquals(SaveFromChat.ALREADY_SAVED, repo.offer(row.id).route)
    }

    @Test fun `MF-18 PK-09 filling the missing brand finds the saved food and makes no duplicate`() = runBlocking {
        stored("one")
        val (row, food) = gapOffer(capture(full.copy(brand = null)))
        assertEquals(RequestedSave.MATCHED, repo.saveRequested(row.id, food.copy(brand = "Example Snacks")))
        assertEquals(1, foods.snapshot().size)
    }

    @Test fun `MF-18 PK-09 a saved food with the same barcode but other values is kept and offered for update`() = runBlocking {
        stored("one", barcode = "08901234567890", kcal = 200.0, name = "Old name", brand = "Other", size = "1 kg")
        val row = entry(capture(barcode = "08901234567890"))
        val food = requireNotNull(repo.offer(row.id).food)
        assertEquals(RequestedSave.DIFFERENT, repo.saveRequested(row.id, food))
        assertEquals(200.0, foods.snapshot().single().food.nutrients["kcal"])
        assertEquals(180.0, dao.entry(row.id)!!.kcal, 1e-9)
        assertEquals("one", repo.offer(row.id).existing?.id)
    }

    @Test fun `MF-18 PK-09 several matching saved foods are reviewed, never picked or duplicated`() = runBlocking {
        stored("one"); stored("two", kcal = 130.0)
        val row = entry(capture())
        val offer = repo.offer(row.id)
        assertEquals(SaveFromChat.REVIEW_MATCHES, offer.route)
        assertEquals(RequestedSave.AMBIGUOUS, repo.saveRequested(row.id, capture().food))
        assertEquals(2, foods.snapshot().size)
        assertNull(dao.entry(row.id)?.my_food_id)
    }

    @Test fun `MF-18 PK-09 gaps that turn out to match several saved foods make no third food`() = runBlocking {
        stored("one"); stored("two", kcal = 130.0)
        val (row, food) = gapOffer(capture(full.copy(brand = null)))
        assertEquals(RequestedSave.AMBIGUOUS, repo.saveRequested(row.id, food.copy(brand = "Example Snacks")))
        assertEquals(2, foods.snapshot().size)
        assertNull(dao.entry(row.id)?.my_food_id)
    }

    @Test fun `MF-18 PK-09 the exact barcode wins over same-name foods`() = runBlocking {
        stored("one"); stored("two", barcode = "08901234567890")
        val row = entry(capture(barcode = "08901234567890"))
        val food = requireNotNull(repo.offer(row.id).food)
        assertEquals(RequestedSave.MATCHED, repo.saveRequested(row.id, food))
        assertEquals("two", dao.entry(row.id)?.my_food_id)
    }

    @Test fun `MF-18 PK-09 a different pack size is a different food`() = runBlocking {
        stored("one", size = "200 g")
        val (row, food) = gapOffer(capture())
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, food))
        assertEquals(2, foods.snapshot().size)
    }

    @Test fun `MF-18 the chat can be asked again after the saved food was deleted`() = runBlocking {
        val (row, food) = gapOffer(capture())
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, food))
        foods.delete(foods.snapshot().single().id)
        val offer = repo.offer(row.id)
        assertEquals("offer after delete: $offer", SaveFromChat.GAP_EDITOR, offer.route)
        assertEquals(RequestedSave.CREATED, repo.saveRequested(row.id, requireNotNull(offer.food)))
    }

    // ---- first step: the AI session seed carries the record, never a photo ----

    private val blocks = Json.parseToJsonElement("""[
        {"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"PHOTOBYTESZZZZ"}},
        {"type":"text","text":"App context: barcode 8901234567890. Label OCR text: Energy 400 kcal per 100 g"}
    ]""") as JsonArray

    @Test fun `MF-18 CL-09c the seed carries the chat record and no photo`() = runBlocking {
        val record = chatPhotoRecord(listOf(ChatPhotoTurn(blocks, "PHOTOTYPED had some puffs",
            "I read Zorblat puffs, 400 kcal per 100 g")), null, "Zorblat puffs")
        val seed = entry(null).loggedFoodSeed(listOf("Zorblat puffs")).copy(photoRecord = record)
        val prompt = seed.prompt()
        assertTrue(prompt, "Label OCR text: Energy 400 kcal per 100 g" in prompt)
        assertTrue(prompt, "8901234567890" in prompt)
        assertTrue(prompt, "I read Zorblat puffs" in prompt)
        assertFalse(prompt, "PHOTOBYTESZZZZ" in prompt)
        assertFalse(prompt, "base64" in prompt)
    }

    @Test fun `MF-18 PK-09 brand case and spacing do not make a second food`() = runBlocking {
        stored("one")
        val (row, food) = gapOffer(capture(full.copy(brand = null)))
        assertEquals(RequestedSave.MATCHED, repo.saveRequested(row.id, food.copy(brand = "  example   SNACKS ")))
        assertEquals(1, foods.snapshot().size)
    }

    @Test fun `MF-18 PK-03 confirming a label that lacks a required nutrient saves no food`() = runBlocking {
        for ((missing, _) in macros) {
            val row = entry(capture(full.copy(per_100 = per100(macros.filter { it.first != missing }))), status = "proposed")
            repo.approve(row)
            assertTrue("saved without $missing", foods.snapshot().isEmpty())
        }
    }

    @Test fun `MF-18 a proposal label object is label evidence and a plain meal photo is not`() = runBlocking {
        fun proposal(label: String) = Json.parseToJsonElement("""[{"type":"tool_use","id":"t1",
            "name":"propose_food_entries","input":{"items":[{"name":"Zorblat puffs"$label}]}}]""") as JsonArray
        val photo = ChatPhotoTurn(blocks, "puffs", "Here is the estimate")
        val mealOnly = ChatPhotoTurn(Json.parseToJsonElement(
            """[{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"PHOTOBYTESZZZZ"}}]""") as JsonArray,
            "lunch", "Looks like puffs")
        val seed = entry(null).loggedFoodSeed(emptyList())
        val labelled = chatPhotoRecord(listOf(photo),
            proposal(""","label":{"name":"Zorblat puffs","basis":"g","per_100":[{"nutrient":"kcal","amount":400}]}"""), "Zorblat puffs")
        assertTrue(labelled.toString(), seed.copy(photoRecord = labelled).hasLabelRecord)
        assertFalse(labelled.toString(), "PHOTOBYTESZZZZ" in seed.copy(photoRecord = labelled).prompt())
        val plain = chatPhotoRecord(listOf(mealOnly), proposal(""), "Zorblat puffs")
        assertFalse(plain.toString(), seed.copy(photoRecord = plain).hasLabelRecord)
    }
}
