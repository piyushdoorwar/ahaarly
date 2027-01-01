package com.piyushdoorwar.ahaarly.cost

import android.content.Context
import android.net.Uri
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.core.barcode.ScanFirstCapture
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.PhotoKind
import com.piyushdoorwar.ahaarly.core.chat.PhotoRouting
import com.piyushdoorwar.ahaarly.core.chat.ReplyLimit
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.lookup.WebSearch
import com.piyushdoorwar.ahaarly.core.lookup.WebSearchCard
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan
import com.piyushdoorwar.ahaarly.core.plan.MealSlots
import com.piyushdoorwar.ahaarly.core.plan.PlannerPrompt
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.*
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** CM-07: the scenarios, each driving the app's own repository and Claude client (CM-01). */

private const val KEY = "relay" // the relay holds the real credential; the app code never sees it
private val ZONE = ZoneId.of("Asia/Kolkata")

/** A scenario that did not happen as described; [reason] is a fixed category, never provider text. */
class ScenarioFailed(val reason: String) : Exception(reason)

class Photos(private val dir: File, private val meal: File?, private val label: File?) {
    private var count = 0
    fun meal(): File = CostData.photo(next(), meal, label = false)
    fun label(): File = CostData.photo(next(), label, label = true)
    private fun next() = File(dir.apply { mkdirs() }, "staged-${++count}.jpg")
}

/** One scenario's fresh, in-memory app: its own database and chat. */
internal class World(
    context: Context, meter: CostMeter, val heavy: Boolean, photoRouting: PhotoRouting = PhotoRouting.SHIPPED,
) : AutoCloseable {
    private val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).build()
    val dao = db.dayDao()
    val claude = ClaudeService(
        loadTool = { File("src/main/assets/$it.json").readText() },
        connect = { token, purpose -> ClaudeService.client(token, purpose, meter.url) },
    )
    private val health = HealthConnectGateway(context)
    private val catalog = mutableMapOf<String, com.piyushdoorwar.ahaarly.core.model.MyFood>()
    private val photos = PhotoStore(context)
    val chat = DayChatRepository(db, photos, claude, health, null, { catalog[it] }, { emptyList() }, { null },
        photoRouting)
    val foods = MyFoodRepository(db)
    val settings = Settings(photoDays = 7, aboutMe = if (heavy) CostData.heavyProfile else AboutMe())
    val now: ZonedDateTime = ZonedDateTime.now(ZONE)
    val day: LocalDate = DayBoundary.dayOf(now.toInstant(), ZONE)
    private val chatId = "day:$day"

    override fun close() = db.close()

    /** S2: 40 saved foods, 12 exchanges and a full profile. */
    suspend fun makeHeavy(exchanges: Int = 12, savedFoods: Int = 40) {
        CostData.savedFoods(savedFoods).forEach { foods.save(it) }
        val start = now.toInstant().toEpochMilli() - 3_600_000
        dao.insertConversation(Conversation(chatId, day.toString(), start, start, "Invented day"))
        CostData.exchanges(exchanges).forEachIndexed { i, (said, answered) ->
            dao.insert(ChatMessage(RecordIds.new(), day.toString(), "user", said,
                api_content = JsonArray(listOf(RequestPlan.userText(day, now, said))).toString(),
                created_at = start + i * 2, chat_id = chatId))
            dao.insert(ChatMessage(RecordIds.new(), day.toString(), "assistant", answered,
                api_content = JsonArray(listOf(RequestPlan.text(answered))).toString(),
                created_at = start + i * 2 + 1, chat_id = chatId))
        }
    }

    suspend fun loggedEntries(daysAgo: Long) {
        val date = day.minusDays(daysAgo)
        val at = date.atTime(13, 0).atZone(ZONE)
        dao.insertEntries((1..3).map { i ->
            FoodEntry(RecordIds.new(), date.toString(), at.toInstant().toEpochMilli(), at.offset.totalSeconds, "lunch",
                "Invented millet bowl $i", null, 1.0, "bowl", 320.0, 12.0, 45.0, 9.0, null, "{}", "high", null,
                proposal_message_id = null, status = "confirmed", created_at = at.toInstant().toEpochMilli(),
                updated_at = at.toInstant().toEpochMilli())
        })
    }

    /** One message of mine and everything it triggers, including lookups, corrections and the title. */
    suspend fun turn(text: String, photo: File? = null, read: PhotoLabelRead? = null, choice: List<String>? = null) {
        val id = chat.startTurn(chatId, day, text, listOfNotNull(photo), now, choice,
            labelReads = listOfNotNull(read))
        val failure = chat.complete(chatId, id, KEY, settings, now, onText = {},
            preflightReads = read?.let { listOf(it) }, preflightDecoded = read?.let { listOf(it.barcodes) })
        if (failure != null) throw ScenarioFailed("turn_failed")
        chat.autoTitleIfDue(chatId, KEY, settings)
    }

    /**
     * MR-11: one photo message in an empty chat, prepared by the app's own code (DC-11 size, JPEG
     * quality and no metadata) and sent as an image. Null when the app got a reply it could use, else why not.
     */
    suspend fun photoTurn(text: String, photo: File, onText: (String) -> Unit = {}, onStatus: (String) -> Unit = {}): String? {
        val read = noText()
        val id = chat.startTurn(chatId, day, text, listOf(photos.stage(Uri.fromFile(photo))), now, labelReads = listOf(read))
        return chat.complete(chatId, id, KEY, settings, now, onText, onStatus, preflightReads = listOf(read),
            preflightDecoded = listOf(emptySet()))
    }

    private var said: String? = null

    /** MR-11: the next message in the same chat; [choice] answers an open choice card as a tap does (SK-44). */
    suspend fun followUp(text: String, choice: List<String>?): String? {
        said = chat.startTurn(chatId, day, text, emptyList(), now, choice)
        return followUpAgain(retry = false)
    }

    /** The app's Retry of that message. */
    suspend fun followUpAgain(retry: Boolean = true): String? =
        chat.complete(chatId, requireNotNull(said), KEY, settings, now, onText = {}, explicitRetry = retry)

    suspend fun lastReply(): ChatMessage? = dao.messages(chatId).lastOrNull { it.role == "assistant" }
    suspend fun messages(): List<ChatMessage> = dao.messages(chatId)
    suspend fun usage(): List<UsageRow> = db.backupDao().usage()

    /** What the review card shows: foods with their totals, and drinks that belong to no food. */
    suspend fun proposal(): Pair<List<ProposedFood>, List<String>> {
        val reply = dao.messages(chatId).lastOrNull { it.role == "assistant" }?.id ?: return emptyList<ProposedFood>() to emptyList()
        val foods = dao.proposalEntries(reply).map { entry ->
            ProposedFood(listOfNotNull(entry.brand, entry.name).joinToString(" "),
                Json.decodeFromString<Map<String, Double>>(entry.nutrients) + mapOf("kcal" to entry.kcal,
                    "protein_g" to entry.protein_g, "carbs_g" to entry.carbs_g, "fat_g" to entry.fat_g) +
                    listOfNotNull(entry.fiber_g?.let { "fiber_g" to it }),
                "${Numbers.text(entry.quantity, entry.unit)} ${entry.unit}")
        }
        return foods to db.drinkDao().proposal(reply).filter { it.foodEntryId == null }.map { it.label }
    }

    suspend fun hasProposal(): Boolean = dao.messages(chatId).lastOrNull { it.role == "assistant" }
        ?.let { dao.proposalEntries(it.id).isNotEmpty() } == true

    /** MR-08: why each chat request went to its model, oldest first, without titles. */
    suspend fun usageReasons(): List<String> = db.backupDao().usage().mapNotNull { it.route }.filter { it != "title" }

    suspend fun title() {
        chat.suggestTitle(chatId, KEY, settings)
    }

    /** MP-62/63, as MealPlanViewModel assembles it. */
    suspend fun planDay() {
        val preferences = settings.aboutMe.foodPreferences
        val digest = MealPlanningContext(dao, health).digest(settings, day, ZONE, now.toInstant()).text()
        val prompt = PlannerPrompt.userTurn(now, preferences, MealSlots.chosen(preferences.mealSlots), FixedMealPlan(),
            digest, emptyList(), "Plan my meals for tomorrow")
        val route = ModelRouting.chat(newPhotos = false)
        claude.plan(KEY, route, PlannerPrompt.system, prompt, onComplete = dao.recordUsage("chat", route))
    }

    /** MF editor, as MyFoodsViewModel assembles a first message. */
    suspend fun foodDraft(text: String, photo: File?) {
        val content = JsonArray(RequestPlan.textBlocks(text, ScanFirstCapture.from(null).context()) +
            listOfNotNull(photo?.let(::imageBlock)))
        val message = buildJsonObject { put("role", "user"); put("content", content) }
        val route = ModelRouting.chat(newPhotos = photo != null, kind = PhotoKind.LABEL)
        claude.foodReply(KEY, route, listOf(JsonObjectMessage(message.toString())), purpose = "my_food",
            maxTokens = ReplyLimit.tokens(photo != null),
            onComplete = dao.recordUsage("my_food", route)) {}
    }

    suspend fun barcodeSearch() {
        val route = ModelRouting.chat(newPhotos = false)
        claude.searchBarcode(KEY, route, "08900000000012", dao.recordUsage("barcode_web_search", route))
    }

    /** LT-12: the card's Search, then the follow-up message, as DayViewModel does it. */
    suspend fun cardSearch() {
        val at = now.toInstant().toEpochMilli() - 60_000
        val query = "Invented millet puffs Grainby"
        val asked = "Log one pack of invented millet puffs"
        val assistant = RecordIds.new()
        dao.insertConversation(Conversation(chatId, day.toString(), at, at, "Invented day"))
        dao.insert(ChatMessage(RecordIds.new(), day.toString(), "user", asked,
            api_content = JsonArray(listOf(RequestPlan.userText(day, now, asked))).toString(), created_at = at, chat_id = chatId))
        val call = buildJsonObject {
            put("type", "tool_use"); put("id", "toolu_invented_search"); put("name", WebSearch.TOOL)
            putJsonObject("input") { put("query", query) }
        }
        dao.insert(ChatMessage(assistant, day.toString(), "assistant", null,
            api_content = JsonArray(listOf(call)).toString(), created_at = at + 1, chat_id = chatId))
        dao.insertAction(ChatActionRow(assistant, assistant, WebSearch.ACTION, Json.encodeToString(WebSearchCard(query))))
        val route = ModelRouting.chat(newPhotos = false)
        val result = claude.searchWeb(KEY, route, query, dao.recordUsage("chat_web_search", route))
        dao.updateActionPayload(assistant, "ready", Json.encodeToString(WebSearchCard(query, result)))
        dao.transitionAction(assistant, "ready", "done")
        turn("Search the web", choice = emptyList())
    }

    // CM-07: the three paths that make no AI request.
    suspend fun quickEntry() {
        val text = "2 glasses of water"
        val read = chat.quickRead(text, settings, day, now)
        if (!read.complete) throw ScenarioFailed("not_local")
        chat.saveLocalTurn(chatId, day, text, read, settings, now)
    }

    suspend fun ruleLabel(photo: File) {
        val read = PhotoLabelRead(emptySet(), CostData.CLEAR_LABEL, LabelRules.read(CostData.CLEAR_LABEL))
        val done = chat.tryLocalLabelTurn(chatId, day, "Log 30 g of Invented bran flakes", listOf(photo), settings, now,
            RecordIds.new()) { read }
        if (!done) throw ScenarioFailed("not_local")
    }

    suspend fun knownBarcode(inMyFoods: Boolean) {
        val code = "08900000000029"
        val food = CostData.savedFoods(1).single().copy(barcode = code)
        if (inMyFoods) foods.save(food) else catalog[code] = food
        val found = if (inMyFoods) foods.findByBarcode(code)?.food else catalog[code]
        if (found == null) throw ScenarioFailed("not_local")
        val at = now.toInstant().toEpochMilli()
        chat.saveBarcodeProposal(chatId, day, FoodEntry(RecordIds.new(), day.toString(), at, now.offset.totalSeconds,
            "snack", requireNotNull(found.name), found.brand, 100.0, "g", 150.0, 6.0, 20.0, 5.0, null, "{}", "high",
            null, source = if (inMyFoods) "my_food" else "catalog", proposal_message_id = null, created_at = at,
            updated_at = at), settings, now)
    }
}

internal fun imageBlock(file: File): JsonObject = buildJsonObject {
    put("type", "image")
    putJsonObject("source") {
        put("type", "base64"); put("media_type", "image/jpeg")
        put("data", Base64.getEncoder().encodeToString(file.readBytes()))
    }
}

private fun ocrRead(text: String) = PhotoLabelRead(emptySet(), text, LabelRules.read(text))
private fun noText() = PhotoLabelRead(emptySet(), "", LabelRules.read(""))

/**
 * One CM-07 row. A [chat] scenario is measured cold, shared warm and warm (CM-06); the others as
 * sent. [happened] rejects a run in which the described action did not take place.
 */
internal class Scenario(
    val id: String,
    val chat: Boolean,
    val heavy: Boolean = false,
    val forced: Boolean = false,
    val prepare: suspend World.(Photos) -> Unit = {},
    val setup: suspend World.(Photos) -> Unit = {},
    val action: suspend World.(Photos) -> Unit,
    val more: suspend World.(Photos) -> Unit = {},
    val happened: (List<Call>) -> Boolean = { true },
)

private suspend fun World.lookedAtLog() {
    loggedEntries(1)
    loggedEntries(2)
}

private const val HEAVY_MEAL = "For lunch I had 2 rotis, a katori of dal and a bowl of curd rice"
private fun usedLookup(calls: List<Call>) = calls.any { call -> call.tools.any { it in Lookups.names } }

internal val scenarios = listOf(
    Scenario("S1", chat = true,
        action = { turn("I had 2 rotis and a bowl of dal for lunch") },
        more = { turn("I also had a 200 ml glass of buttermilk") }),
    Scenario("S2", chat = true, heavy = true,
        prepare = { makeHeavy() },
        action = { turn(HEAVY_MEAL) },
        more = { turn("Then a medium apple in the afternoon") }),
    Scenario("S3", chat = true, heavy = true,
        prepare = { makeHeavy() },
        setup = { turn(HEAVY_MEAL); if (!hasProposal()) throw ScenarioFailed("no_proposal_to_correct") },
        action = { turn("Actually it was 3 rotis") },
        more = { turn("Make the dal 2 katoris") }),
    Scenario("S4", chat = true, heavy = true,
        prepare = { makeHeavy() },
        action = { photos -> turn("My lunch", photos.meal(), noText()) },
        more = { photos -> turn("My dinner", photos.meal(), noText()) }),
    Scenario("S5", chat = true, heavy = true, forced = true,
        prepare = { makeHeavy() },
        action = { turn(HEAVY_MEAL) },
        more = { turn("For dinner I had a bowl of vegetable pulao and a cup of curd") },
        happened = { calls -> calls.any { it.effort == "high" } && calls.any { it.effort == "medium" } }),
    Scenario("S6", chat = true,
        action = { photos -> turn("I ate 40 g of this", photos.label(), ocrRead(CostData.UNCLEAR_LABEL)) },
        more = { photos -> turn("I ate 25 g more of this", photos.label(), ocrRead(CostData.UNCLEAR_LABEL)) }),
    Scenario("S7", chat = true,
        action = { photos -> turn("I ate 40 g of this", photos.label(), noText()) },
        more = { photos -> turn("I ate 25 g more of this", photos.label(), noText()) }),
    Scenario("S8", chat = false, action = { barcodeSearch() },
        happened = { calls -> calls.sumOf { it.tokens.searches } > 0 }),
    Scenario("S9", chat = true, heavy = true,
        prepare = { makeHeavy(); lookedAtLog() },
        action = { turn("How much protein did I log yesterday? Check my food log.") },
        more = { turn("And how much energy did I log the day before yesterday? Check my food log.") },
        happened = ::usedLookup),
    Scenario("S10", chat = false, heavy = true, prepare = { lookedAtLog() }, action = { planDay() }),
    Scenario("S11-text", chat = false,
        action = { foodDraft("Invented ragi cookies by Grainby, per 30 g: 140 kcal, protein 3 g, carbs 18 g, fat 6 g", null) }),
    Scenario("S11-photo", chat = false, action = { photos -> foodDraft("Save this food", photos.label()) }),
    Scenario("S12", chat = false, heavy = true, prepare = { makeHeavy() }, action = { title() }),
    Scenario("S13", chat = false, action = { cardSearch() },
        happened = { calls -> calls.sumOf { it.tokens.searches } > 0 }),
)
