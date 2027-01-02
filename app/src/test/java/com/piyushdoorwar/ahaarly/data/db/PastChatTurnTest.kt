package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.chat.ToolPairing
import com.piyushdoorwar.ahaarly.core.time.ChatDay
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** NC-06..NC-12: messages sent to Claude from a past chat, through the real day chat against a fake endpoint. Foods are invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class PastChatTurnTest {
    private lateinit var db: AhaarlyDatabase
    private lateinit var dao: DayDao
    private lateinit var server: HttpServer
    private lateinit var chat: DayChatRepository
    private val settings = Settings(photoDays = 7)
    private val yesterday = LocalDate.parse("2026-12-31")
    private val today = yesterday.plusDays(1)
    private val zone = ZoneOffset.UTC
    private val late = today.atTime(0, 5).atZone(zone)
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

    private fun id(daily: LocalDate?) = daily?.let(ChatDay::id) ?: "started"

    private suspend fun send(daily: LocalDate?, text: String, at: ZonedDateTime = late, answeredAt: ZonedDateTime = at): List<FoodEntry> {
        assertNull(chat.complete(id(daily), chat.startTurn(id(daily), daily, text, emptyList(), at), key, settings, answeredAt, onText = {}))
        return card(daily)
    }
    private suspend fun card(daily: LocalDate?) = dao.proposalEntries(dao.messages(id(daily)).last { it.role == "assistant" }.id)
    private fun FoodEntry.at() = date to Instant.ofEpochMilli(eaten_at).atZone(zone).toLocalDateTime().toString()

    @Test fun `NC-06 NC-08 NC-10 a null date is the chat's day, in today's, a past and a started chat`() = runBlocking {
        for ((daily, expected) in listOf(today to "2027-01-01T00:05", yesterday to "2026-12-31T20:30", yesterday.minusDays(9) to "2026-12-22T20:30", null to "2027-01-01T00:05")) {
            replies += { stream(it, proposal(item())) }
            assertEquals(expected.take(10) to expected, send(daily, "invented dal").single().at())
        }
        assertTrue(rejected.isEmpty())
    }

    @Test fun `NC-07 NC-10 a past chat accepts today and sends tomorrow back to Claude`() = runBlocking {
        replies += { stream(it, proposal(item(day = "$today"))) }
        assertEquals("$today" to "2027-01-01T00:05", send(yesterday, "I just had invented milk").single().at())
        replies += { stream(it, proposal(item(day = "${today.plusDays(1)}"))) }
        replies += { stream(it, proposal(item())) }
        assertEquals("$yesterday", send(yesterday, "invented dal").single().date)
        assertEquals(3, requests.size)
        assertTrue("after the local date the message was sent" in requests.last().toString())
    }

    @Test fun `NC-08 dal at 23 30 is yesterday's in yesterday's chat and is asked about in today's`() = runBlocking {
        val at = today.atTime(0, 10).atZone(zone)
        replies += { stream(it, proposal(item(time = "23:30"))) }
        assertEquals("$yesterday" to "2026-12-31T23:30", send(yesterday, "dal at 23:30", at).single().at())
        replies += { stream(it, proposal(item(time = "23:30"))) }
        replies += { stream(it, Words("Was that yesterday?")) }
        assertTrue(send(today, "dal at 23:30", at).isEmpty())
        assertTrue("after the message was sent; ask the user when" in requests.last().toString())
    }

    @Test fun `NC-10 a drink follows the same days`() = runBlocking {
        suspend fun drink(day: String?): DrinkEntry {
            replies += { stream(it, Call("toolu_drink_${requests.size}", "propose_food_entries", """{"items":[],"drinks":[{"name":"Water","plain_water":true,"volume_ml":250${
                day?.let { date -> ""","food_date":"$date"""" }.orEmpty()}}],"replaces_open_proposal":false}""")) }
            send(yesterday, "250 ml of invented water")
            return db.drinkDao().proposal(dao.messages(id(yesterday)).last().id).single()
        }
        assertEquals("$yesterday", drink(null).date)
        assertEquals("$today", drink("$today").date)
    }

    @Test fun `NC-11 a question with no day is about the chat's day, and today is today`() = runBlocking {
        dao.insertEntries(listOf(logged("past", yesterday), logged("new", today)))
        for ((input, day) in listOf("""{"type":"show_log"}""" to yesterday, """{"type":"show_log","date":"$today"}""" to today)) {
            replies += { stream(it, Call("toolu_log_${requests.size}", "request_app_action", input)) }
            send(yesterday, "what is my total")
            val action = dao.actionsForMessage(dao.messages(id(yesterday)).last().id).single { it.type == "show_log" }
            assertEquals("$day", Json.decodeFromString<ActionDetails>(action.payload).date)
        }
    }

    @Test fun `NC-11 a correction changes that day's entry, and can move it to today`() = runBlocking {
        dao.insertEntries(listOf(logged("past", yesterday)))
        replies += { stream(it, proposal(item(quantity = 0.5, replaces = "past"))) }
        assertEquals("$yesterday", send(yesterday, "the dal was half").single().date)
        replies += { stream(it, proposal(item(quantity = 1.0, replaces = "past", day = "$today", time = "00:01"))) }
        assertEquals("$today", send(yesterday, "the dal was today").single().date)
    }

    @Test fun `NC-12 sent at 23 59 and answered at 00 01 keeps its day and its words`() = runBlocking {
        val sent = yesterday.atTime(23, 59).atZone(zone)
        for (daily in listOf(yesterday, null)) {
            replies += { stream(it, proposal(item())) }
            assertEquals("$yesterday" to "2026-12-31T23:59", send(daily, "invented dal", sent, today.atTime(0, 1).atZone(zone)).single().at())
        }
        assertTrue("Food day: 2026-12-31 (Thu); local time: 2026-12-31 23:59" in requests.last().toString())
    }

    @Test fun `NC-12 Retry the next day still files on the day of the first send`() = runBlocking {
        for (daily in listOf(yesterday, null)) {
            val turn = chat.startTurn(id(daily), daily, "invented dal", emptyList(), yesterday.atTime(22, 0).atZone(zone))
            dao.failReply(turn, "offline")
            replies += { stream(it, proposal(item())) }
            assertNull(chat.complete(id(daily), turn, key, settings, today.atTime(9, 0).atZone(zone), onText = {}, explicitRetry = true))
            assertEquals("$yesterday" to "2026-12-31T22:00", card(daily).single().at())
        }
        // The chat's day is another one than the day of sending.
        val past = yesterday.minusDays(4)
        val turn = chat.startTurn(id(past), past, "invented dal", emptyList(), late)
        replies += { stream(it, proposal(item(day = "${today.plusDays(1)}"))) }
        replies += { stream(it, proposal(item())) }
        assertNull(chat.complete(id(past), turn, key, settings, late.plusDays(1), onText = {}, explicitRetry = true))
        assertEquals("the day after the send is still tomorrow for these words", "$past", card(past).single().date)
    }

    @Test fun `NC-20 today's chat sends nothing of yesterday's conversation`() = runBlocking {
        replies += { stream(it, Words("Noted.")) }
        send(yesterday, "invented halwa", yesterday.atTime(22, 0).atZone(zone))
        replies += { stream(it, Words("Which food do you mean?")) }
        send(today, "one more of the same")
        assertTrue("halwa" !in requests.last().getValue("messages").toString())
        assertNotNull(dao.conversation(id(today)))
    }

    private fun logged(id: String, day: LocalDate) = FoodEntry(
        id = id, date = "$day", eaten_at = day.atTime(0, 1).toInstant(zone).toEpochMilli(), eaten_at_offset = 0,
        meal_type = "dinner", name = "Invented dal", brand = null, quantity = 1.0, unit = "bowl", kcal = 180.0, protein_g = 2.0,
        carbs_g = 40.0, fat_g = 0.0, fiber_g = null, nutrients = "{}", confidence = "high", note = null,
        status = "synced", proposal_message_id = null, created_at = 1, updated_at = 1)

    private fun item(quantity: Double = 1.0, day: String? = null, time: String? = null, replaces: String? = null) =
        """{"name":"Invented dal","quantity":$quantity,"unit":"bowl","meal_type":"dinner","kcal":${180 * quantity},"protein_g":${2 * quantity},"carbs_g":${40 * quantity},""" +
        """"fat_g":0,"fiber_g":null,"extra_nutrients":[],"confidence":"medium","my_food_id":null,"eaten_at_local":${time?.let { "\"$it\"" }},""" +
        """"note":null,"food_date":${day?.let { "\"$it\"" }},"brand":null,"product_size":null,"replaces_entry_id":${replaces?.let { "\"$it\"" }}}"""

    private sealed interface Block
    private class Call(val id: String, val name: String, val input: String) : Block
    private class Words(val text: String) : Block

    private fun proposal(item: String): Block = Call("toolu_ai_${requests.size}",
        "propose_food_entries", """{"items":[$item],"drinks":[],"replaces_open_proposal":false}""")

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
