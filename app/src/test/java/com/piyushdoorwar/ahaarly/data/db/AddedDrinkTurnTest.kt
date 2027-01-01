package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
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
 * DH-35b: a Claude proposal that leaves out the drink row, saved through the real day chat against a fake
 * Claude endpoint. Foods are invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class AddedDrinkTurnTest {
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

    @Test fun `DH-35b the saved card has the linked drink and Claude's turn is unchanged`() = runBlocking {
        replies += { stream(it, proposal(listOf(item("Invented apple juice", 200, "ml"), item("Invented milk", 0.5, "L")))) }
        assertNull(send("200 ml apple juice and half a litre of milk"))
        val reply = dao.messages(chatId).last { it.role == "assistant" }
        val rows = dao.proposalEntries(reply.id)
        val drinks = db.drinkDao().proposal(reply.id)
        assertEquals(mapOf(rows.single { it.name == "Invented apple juice" }.id to 200.0,
            rows.single { it.name == "Invented milk" }.id to 500.0), drinks.associate { it.foodEntryId to it.volumeMl })
        assertTrue(drinks.all { it.status == DRINK_PROPOSED && !it.plainWater })
        assertTrue(""""drinks":[]""" in reply.api_content)
        assertEquals(1, requests.size)
    }

    @Test fun `DH-35b a replacement of a card with the drink switched Off adds none`() = runBlocking {
        replies += { stream(it, proposal(listOf(item("Invented apple juice", 200, "ml")))) }
        assertNull(send("200 ml apple juice"))
        val first = dao.messages(chatId).last { it.role == "assistant" }
        db.drinkDao().delete(db.drinkDao().proposal(first.id).single().id)
        replies += { stream(it, proposal(listOf(item("Invented apple juice", 250, "ml")), replaces = true)) }
        assertNull(send("make it 250 ml"))
        val second = dao.messages(chatId).last { it.role == "assistant" }
        assertEquals(250.0, dao.proposalEntries(second.id).single().quantity, 0.0)
        assertTrue(db.drinkDao().proposal(second.id).isEmpty())
    }

    @Test fun `DH-35b asking not to count it saves the food alone`() = runBlocking {
        replies += { stream(it, proposal(listOf(item("Invented apple juice", 200, "ml")))) }
        assertNull(send("200 ml apple juice, don't count it"))
        val reply = dao.messages(chatId).last { it.role == "assistant" }
        assertEquals(1, dao.proposalEntries(reply.id).size)
        assertTrue(db.drinkDao().proposal(reply.id).isEmpty())
    }

    private suspend fun send(text: String) = chat.complete(chatId,
        chat.startTurn(chatId, date, text, emptyList(), now), key, settings, now, onText = {})

    private fun item(name: String, quantity: Number, unit: String) =
        """{"name":"$name","quantity":$quantity,"unit":"$unit","meal_type":"lunch","kcal":90,"protein_g":1,"carbs_g":20,""" +
        """"fat_g":0,"fiber_g":null,"extra_nutrients":[],"confidence":"medium","my_food_id":null,"eaten_at_local":null,""" +
        """"note":null,"food_date":null,"brand":null,"product_size":null,"replaces_entry_id":null}"""

    private sealed interface Block
    private class Call(val id: String, val name: String, val input: String) : Block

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
