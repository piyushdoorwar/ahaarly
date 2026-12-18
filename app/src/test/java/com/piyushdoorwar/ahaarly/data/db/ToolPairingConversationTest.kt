package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.chat.QuickItem
import com.piyushdoorwar.ahaarly.core.chat.QuickRead
import com.piyushdoorwar.ahaarly.core.chat.ToolPairing
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * CL-08a: a real multi-turn day chat, saved in Room and sent to a fake Claude endpoint that
 * rejects any request whose tool calls and results do not pair, as the API does. The stored
 * transcript is checked too, so the request-level repair cannot hide a broken save order.
 * Foods are invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class ToolPairingConversationTest {
    private lateinit var db: AhaarlyDatabase
    private lateinit var dao: DayDao
    private lateinit var server: HttpServer
    private lateinit var chat: DayChatRepository
    private val settings = Settings(photoDays = 7, hydrationSync = true)
    private val date = LocalDate.parse("2026-12-10")
    private val zone = ZoneOffset.UTC
    private val now = date.atTime(15, 0).atZone(zone)
    private val chatId = "day:$date"
    private val key = "fixture-token"

    private class Reply(val status: Int, val body: String, val before: () -> Unit = {})

    private val replies = LinkedBlockingQueue<(JsonObject) -> Reply>()
    private val rejected = Collections.synchronizedList(mutableListOf<String>())
    private val requests = Collections.synchronizedList(mutableListOf<JsonObject>())

    @Before fun open() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).build()
        dao = db.dayDao()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/messages") { exchange ->
            exchange.use {
                val body = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
                requests += body
                val problems = ToolPairing.problems(body.getValue("messages").jsonArray.map { it.jsonObject })
                val reply = if (problems.isNotEmpty()) {
                    rejected += problems
                    Reply(400, """{"type":"error","error":{"type":"invalid_request_error","message":"${problems.first()}"}}""")
                } else {
                    val next = replies.poll(10, TimeUnit.SECONDS) ?: error("No scripted reply left")
                    next(body)
                }
                reply.before()
                val data = reply.body.encodeToByteArray()
                exchange.responseHeaders.add("Content-Type",
                    if (reply.status == 200) "text/event-stream" else "application/json")
                exchange.responseHeaders.add("request-id", "req_fixture")
                exchange.sendResponseHeaders(reply.status, data.size.toLong())
                exchange.responseBody.write(data)
            }
        }
        server.start()
        val claude = ClaudeService(
            loadTool = { File("src/main/assets/$it.json").readText() },
            connect = { token, purpose -> ClaudeService.client(token, purpose, "http://127.0.0.1:${server.address.port}") },
        )
        chat = DayChatRepository(db, PhotoStore(context), claude, HealthConnectGateway(context))
    }

    @After fun close() {
        server.stop(0)
        db.close()
    }

    @Test fun `CL-08a every request and the stored chat pair tool calls and results across a mixed conversation`() = runBlocking {
        // 1. A Claude proposal.
        replies += { stream(it, text("Here is your lunch."), proposal("toolu_ai_1", "Invented millet bowl")) }
        assertNull(send("Invented millet bowl for lunch"))
        assertPaired()

        // 2. A food picked in chat (MP-73), 3. a quick read, 4. a barcode scan: all local turns.
        chat.saveChosenFood(chatId, date, food("00000000-0000-4000-8000-000000000011", "Invented dal", "my_food")
            .copy(my_food_id = "food-1"), settings, now)
        assertPaired()
        chat.saveLocalTurn(chatId, date, "Invented snack and water", QuickRead(listOf(
            QuickItem.Food("Invented snack", 100.0, "g", MealType.fromKey("lunch"),
                mapOf("kcal" to 100.0, "protein_g" to 5.0, "carbs_g" to 11.0, "fat_g" to 4.0)),
            QuickItem.Water(250.0)), true), settings, now)
        assertPaired()
        chat.saveBarcodeProposal(chatId, date, food("00000000-0000-4000-8000-000000000012", "Invented oat drink", "barcode"),
            settings, now)
        assertPaired()

        // 5. A lookup round, then a text answer, right after the local turns.
        replies += { stream(it, text("Let me check."), call("toolu_lookup_1", "search_my_foods", """{"query":"invented dal"}""")) }
        replies += { stream(it, text("You have no saved food by that name.")) }
        assertNull(send("Do I have invented dal saved?"))
        assertPaired()

        // 6. A failed attempt, then a retry of the same turn.
        replies += { Reply(529, """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""") }
        val retried = chat.startTurn(chatId, date, "Invented lentil soup", emptyList(), now)
        assertTrue(runCatching { chat.complete(chatId, retried, key, settings, now, onText = {}) }.isFailure)
        replies += { stream(it, proposal("toolu_ai_2", "Invented lentil soup")) }
        assertNull(chat.complete(chatId, retried, key, settings, now, onText = {}, explicitRetry = true))
        assertPaired()

        // 7. Meal plan Add to today's log while Claude is still answering: the case from the phone.
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        replies += { body -> stream(body, proposal("toolu_ai_3", "Invented paneer wrap")).let { reply ->
            Reply(reply.status, reply.body, before = { started.countDown(); release.await(10, TimeUnit.SECONDS) })
        } }
        val dinner = chat.startTurn(chatId, date, "Invented paneer wrap for dinner", emptyList(), now)
        val inFlight = async { chat.complete(chatId, dinner, key, settings, now, onText = {}) }
        assertTrue(withContext(Dispatchers.IO) { started.await(10, TimeUnit.SECONDS) })
        assertNotNull(chat.addPlannedMeal("dinner", PlannedMeal("dinner", "Invented meal", listOf(
            PlannedItem("Invented dal", "1 bowl", 200.0, 12.0, 30.0, 4.0, 5.0, emptyList(), emptyList()))), settings, now))
        release.countDown()
        assertNull(inFlight.await())
        assertPaired()
        val stored = dao.messages(chatId).filterNot { it.awaiting_reply || it.api_content == "[]" }
        val turn = stored.indexOfFirst { it.id == dinner }
        assertTrue(stored[turn - 1].api_content.contains("toolu_local_"))
        val firstResult = Json.parseToJsonElement(stored[turn].api_content).jsonArray.first().jsonObject
        assertEquals("tool_result", firstResult.getValue("type").jsonPrimitive.content)
        assertTrue(firstResult.getValue("tool_use_id").jsonPrimitive.content.startsWith("toolu_local_"))

        // 8. The next turn sends the whole conversation, which the API must accept.
        replies += { stream(it, text("Noted.")) }
        assertNull(send("And invented raita"))
        assertPaired()

        assertEquals(emptyList<String>(), rejected)
        assertEquals(7, requests.size)
    }

    @Test fun `CL-08a a chat already saved in a broken order still gets an answer`() = runBlocking {
        // The stored order a phone could hold before this fix: a turn answering a call two messages back.
        val at = now.toInstant().toEpochMilli()
        listOf(
            "user" to """[{"type":"text","text":"Invented millet bowl"}]""",
            "assistant" to """[${proposalBlock("toolu_ai_1", "Invented millet bowl")}]""",
            "user" to """[{"type":"tool_result","tool_use_id":"toolu_ai_1","content":"Logged."},{"type":"text","text":"Add planned dinner"}]""",
            "assistant" to """[{"type":"text","text":"From your meal plan."},${proposalBlock("toolu_local_fixture", "Invented dal")}]""",
            "user" to """[{"type":"tool_result","tool_use_id":"toolu_ai_1","content":"Logged."},{"type":"text","text":"Invented dinner"}]""",
            "assistant" to """[{"type":"text","text":"Noted."}]""",
        ).forEachIndexed { index, (role, content) ->
            dao.insert(ChatMessage("fixture-$index", date.toString(), role, null, api_content = content,
                created_at = at + index, chat_id = chatId))
        }
        assertTrue(ToolPairing.problems(transcript()).isNotEmpty())

        replies += { stream(it, text("Noted again.")) }
        assertNull(send("Invented raita"))
        assertEquals(emptyList<String>(), rejected)
        assertEquals(1, requests.size)
    }

    private suspend fun send(text: String): String? {
        val id = chat.startTurn(chatId, date, text, emptyList(), now)
        return chat.complete(chatId, id, key, settings, now, onText = {})
    }

    private suspend fun transcript(): List<JsonObject> =
        dao.messages(chatId).filterNot { it.awaiting_reply || it.api_content == "[]" }.map {
            buildJsonObject {
                put("role", it.role)
                put("content", Json.parseToJsonElement(it.api_content))
            }
        }

    private suspend fun assertPaired() = assertEquals(emptyList<String>(), ToolPairing.problems(transcript()))

    private fun food(id: String, name: String, source: String): FoodEntry {
        val time = now.toInstant().toEpochMilli() - 3_600_000
        return FoodEntry(id = id, date = date.toString(), eaten_at = time, eaten_at_offset = 0, meal_type = "lunch",
            name = name, brand = null, quantity = 1.0, unit = "bowl", kcal = 150.0, protein_g = 6.0, carbs_g = 20.0,
            fat_g = 4.0, fiber_g = null, nutrients = "{}", confidence = "high", note = null, proposal_message_id = null,
            created_at = time, updated_at = time, source = source)
    }

    private fun proposalInput(name: String) = """{"items":[{"name":"$name","quantity":1,"unit":"bowl","meal_type":"lunch",""" +
        """"kcal":205,"protein_g":10,"carbs_g":30,"fat_g":5,"fiber_g":null,"extra_nutrients":[],"confidence":"medium",""" +
        """"my_food_id":null,"eaten_at_local":null,"note":null,"food_date":null,"brand":null,"product_size":null,""" +
        """"replaces_entry_id":null}],"drinks":[],"replaces_open_proposal":false}"""

    private fun proposalBlock(id: String, name: String) =
        """{"type":"tool_use","id":"$id","name":"propose_food_entries","input":${proposalInput(name)}}"""

    private sealed interface Block
    private class Text(val value: String) : Block
    private class Call(val id: String, val name: String, val input: String) : Block

    private fun text(value: String): Block = Text(value)
    private fun call(id: String, name: String, input: String): Block = Call(id, name, input)
    private fun proposal(id: String, name: String): Block = Call(id, "propose_food_entries", proposalInput(name))

    /** A streamed reply in the API's event format, for the model the request named. */
    private fun stream(request: JsonObject, vararg blocks: Block): Reply {
        val model = request.getValue("model").jsonPrimitive.content
        val events = mutableListOf(
            """{"type":"message_start","message":{"id":"msg_fixture","type":"message","role":"assistant","model":"$model","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":30,"output_tokens":0,"cache_creation_input_tokens":0,"cache_read_input_tokens":0}}}""",
        )
        blocks.forEachIndexed { index, block ->
            when (block) {
                is Text -> {
                    events += """{"type":"content_block_start","index":$index,"content_block":{"type":"text","text":""}}"""
                    events += """{"type":"content_block_delta","index":$index,"delta":{"type":"text_delta","text":${Json.encodeToString(block.value)}}}"""
                }
                is Call -> {
                    events += """{"type":"content_block_start","index":$index,"content_block":{"type":"tool_use","id":"${block.id}","name":"${block.name}","input":{}}}"""
                    events += """{"type":"content_block_delta","index":$index,"delta":{"type":"input_json_delta","partial_json":${Json.encodeToString(block.input)}}}"""
                }
            }
            events += """{"type":"content_block_stop","index":$index}"""
        }
        val stop = if (blocks.any { it is Call }) "tool_use" else "end_turn"
        events += """{"type":"message_delta","delta":{"stop_reason":"$stop","stop_sequence":null},"usage":{"output_tokens":12}}"""
        events += """{"type":"message_stop"}"""
        return Reply(200, events.joinToString("") {
            "event: ${Json.parseToJsonElement(it).jsonObject.getValue("type").jsonPrimitive.content}\ndata: $it\n\n"
        })
    }
}
