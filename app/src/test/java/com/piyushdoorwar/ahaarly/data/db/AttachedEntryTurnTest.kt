package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.chat.SentChange
import com.piyushdoorwar.ahaarly.core.chat.ToolPairing
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Collections
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * FU-09..FU-12, SK-70: a message with an attached entry, through the real day chat against a fake Claude
 * endpoint. Foods are invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class AttachedEntryTurnTest {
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

    @Test fun `SK-70 FU-09 an old entry with a newer namesake is the one that changes`() = runBlocking {
        dao.insertEntries(listOf(food(OLD, "Invented pak", day = "2026-12-01"), food(NEW, "Invented pak"), food("other", "Invented pak", day = "2026-12-01")))
        db.drinkDao().restore(listOf(DrinkEntry("drink", "2026-12-01", 1, 0, "Invented drink", false, 150.0, OLD, null, DRINK_SYNCED)))
        replies += { stream(it, proposal(listOf(item("Invented pak", 2, "piece", OLD, "2026-12-01")))) }
        assertNull(send("make it 2", OLD))
        val mine = dao.messages(chatId).first()
        assertEquals("make it 2", mine.text)
        assertEquals(SentChange("Invented pak", listOf(OLD)), mine.shownChange())
        val sent = requests.single().getValue("messages").toString()
        assertTrue(OLD in sent && "linked_drink_ml" in sent && "sodium" in sent)
        assertEquals(OLD, edits().single().editOriginal()?.id)
        assertEquals(1, requests.size)
    }

    @Test fun `SK-70 a new entry or a change to another one is sent back to Claude`() = runBlocking {
        dao.insertEntries(listOf(food(OLD, "Invented pak"), food(NEW, "Invented tea")))
        replies += { stream(it, proposal(listOf(item("Invented pak", 2, "piece")))) }
        replies += { stream(it, proposal(listOf(item("Invented tea", 2, "piece", NEW)))) }
        replies += { stream(it, proposal(listOf(item("Invented pak", 2, "piece", OLD), item("Invented banana", 1, "piece")))) }
        assertNull(send("make it 2", OLD))
        assertEquals(3, requests.size)
        assertEquals(setOf(OLD, null), edits().map { it.editOriginal()?.id }.toSet())
    }

    @Test fun `SK-70 the answer to a question is still about the attached entry and a later message is not`() = runBlocking {
        dao.insertEntries(listOf(food(OLD, "Invented pak", day = "2026-12-01"), food("twin", "Invented pak", day = "2026-12-01"), food(NEW, "Invented tea")))
        replies += { stream(it, Words("How many pieces?")) }
        assertNull(send("more", OLD))
        replies += { stream(it, proposal(listOf(item("Invented pak", 3, "piece", OLD, "2026-12-01")))) }
        assertNull(send("3"))
        assertEquals(OLD, edits().single().editOriginal()?.id)
        replies += { stream(it, proposal(listOf(item("Invented tea", 2, "piece", NEW)))) }
        assertNull(send("the tea was 2"))
        assertEquals(NEW, edits().single().editOriginal()?.id)
        assertEquals(3, requests.size)
    }

    @Test fun `SK-70 remove it means the attached entry and nothing else can go`() = runBlocking {
        dao.insertEntries(listOf(food(OLD, "Invented pak"), food(NEW, "Invented tea")))
        replies += { stream(it, Call("toolu_delete_1", "request_app_action", """{"type":"delete_entry","entry_id":"$NEW"}""")) }
        replies += { stream(it, Call("toolu_delete_2", "request_app_action", """{"type":"delete_entry"}""")) }
        assertNull(send("remove it", OLD))
        val action = dao.actionsForMessage(dao.messages(chatId).last().id).single { it.type == "delete_entry" }
        assertEquals(listOf(OLD), Json.decodeFromString<ActionDetails>(action.payload).targets.map { it.id })
        assertEquals(2, requests.size)
    }

    @Test fun `FU-10 FU-11 a message whose entries are gone is not sent, and a retry carries the values of now`() = runBlocking {
        dao.insertEntries(listOf(food(OLD, "Invented pak"), food(NEW, "Invented tea")))
        val turn = chat.startTurn(chatId, date, "make it 2", emptyList(), now, change = ChangeReply(listOf(OLD, "gone"), listOf("Invented pak", "Gone")))
        assertEquals("Invented pak", dao.messages(chatId).single().shownChange()?.title)
        dao.updateEntries(listOf(requireNotNull(dao.entry(OLD)).copy(quantity = 5.0)))
        replies += { stream(it, proposal(listOf(item("Invented pak", 2, "piece", OLD)))) }
        assertNull(chat.complete(chatId, turn, key, settings, now, onText = {}))
        assertTrue("\\\"quantity\\\":5.0" in requests.single().getValue("messages").toString())

        val later = chat.startTurn(chatId, date, "make it 3", emptyList(), now.plusMinutes(1), change = ChangeReply(listOf(NEW), listOf("Invented tea")))
        dao.updateEntries(listOf(requireNotNull(dao.entry(NEW)).copy(status = "pending_delete")))
        assertEquals(ReplyFailure.ENTRY_GONE, chat.complete(chatId, later, key, settings, now, onText = {}))
        assertEquals(1, requests.size)
        assertTrue(runCatching { chat.startTurn(chatId, date, "again", emptyList(), now, change = ChangeReply(listOf(NEW))) }.isFailure)
        assertEquals("make it 3", dao.messages(chatId).last().text)
    }

    @Test fun `FU-12 an older message keeps its stored turn and shows no reference`() {
        val text = "Change the Invented pak: make it 2\n\nSelected entry reference(s): $OLD"
        val message = ChatMessage("m", "$date", "user", text, api_content = "[]", created_at = 1)
        assertEquals("make it 2", message.ownWords())
        assertEquals("Invented pak", message.shownChange()?.title)
        assertEquals(text, message.text)
        assertEquals("Plain words", message.copy(text = "Plain words").ownWords())
        assertNull(message.copy(text = "Plain words").shownChange())
    }

    private suspend fun edits() = dao.proposalEntries(dao.messages(chatId).last { it.role == "assistant" }.id)

    private fun food(id: String, name: String, day: String = "$date") = FoodEntry(
        id = id, date = day, eaten_at = LocalDate.parse(day).atTime(13, 0).toInstant(zone).toEpochMilli(), eaten_at_offset = 0,
        meal_type = "snack", name = name, brand = null, quantity = 1.0, unit = "piece", kcal = 90.0, protein_g = 1.0,
        carbs_g = 20.0, fat_g = 0.0, fiber_g = null, nutrients = if (id == OLD) """{"sodium":0.1}""" else "{}", confidence = "high", note = null,
        status = "synced", proposal_message_id = null, hc_version = 1, created_at = 1, updated_at = 1)

    private suspend fun send(text: String, vararg attached: String) = chat.complete(chatId,
        chat.startTurn(chatId, date, text, emptyList(), now,
            change = attached.takeIf { it.isNotEmpty() }?.let { ChangeReply(it.toList(), listOf("Invented pak")) }), key, settings, now, onText = {})

    private fun item(name: String, quantity: Number, unit: String, replaces: String? = null, day: String? = null) =
        """{"name":"$name","quantity":$quantity,"unit":"$unit","meal_type":"snack","kcal":180,"protein_g":2,"carbs_g":40,""" +
        """"fat_g":0,"fiber_g":null,"extra_nutrients":[${if (replaces == OLD) """{"nutrient":"sodium","amount":0.2}""" else ""}],"confidence":"medium","my_food_id":null,"eaten_at_local":null,""" +
        """"note":null,"food_date":${day?.let { "\"$it\"" }},"brand":null,"product_size":null,"replaces_entry_id":${replaces?.let { "\"$it\"" }}}"""

    private sealed interface Block
    private class Call(val id: String, val name: String, val input: String) : Block
    private class Words(val text: String) : Block

    private fun proposal(items: List<String>, replaces: Boolean = false): Block = Call("toolu_ai_${requests.size}",
        "propose_food_entries", """{"items":[${items.joinToString(",")}],"drinks":[],"replaces_open_proposal":$replaces}""")

    /** A streamed reply in the API's event format, for the model the request named. */
    private fun stream(request: JsonObject, vararg blocks: Block): Reply {
        val model = request.getValue("model").jsonPrimitive.content
        val events = mutableListOf(
            """{"type":"message_start","message":{"id":"msg_fixture","type":"message","role":"assistant","model":"$model","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":30,"output_tokens":0,"cache_creation_input_tokens":0,"cache_read_input_tokens":0}}}""",
        )
        blocks.forEachIndexed { index, block ->
            when (block) {
                is Words -> {
                    events += """{"type":"content_block_start","index":$index,"content_block":{"type":"text","text":""}}"""
                    events += """{"type":"content_block_delta","index":$index,"delta":{"type":"text_delta","text":${Json.encodeToString(block.text)}}}"""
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

private const val OLD = "01a2d28a-a58e-71a7-a9be-586a1c13da30"
private const val NEW = "01a2d28a-a58e-71a7-a9be-586a1c13da31"
