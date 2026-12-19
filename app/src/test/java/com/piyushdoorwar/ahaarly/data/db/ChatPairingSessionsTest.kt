package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.chat.QuickItem
import com.piyushdoorwar.ahaarly.core.chat.QuickRead
import com.piyushdoorwar.ahaarly.core.chat.ToolPairing
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.RecordIds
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
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * CL-08a: many seeded day chats, each a random mix of what a person does in the chat alone
 * (typed and photo meals, Claude proposals, lookups, choice cards, empty and corrected replies,
 * My Foods picks, barcode scans, quick reads, Log again, confirming and discarding cards,
 * failed, stopped, retried and discarded turns, photos removed by retention). After every
 * step the saved chat, and the history the next request replays from it, must pair every
 * tool call with its result. Foods are invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class ChatPairingSessionsTest {
    private lateinit var server: HttpServer
    private val settings = Settings(photoDays = 7, hydrationSync = true)
    private val date = LocalDate.parse("2026-12-10")
    private val now = date.atTime(15, 0).atZone(ZoneOffset.UTC)
    private val chatId = "day:$date"
    private val key = "fixture-token"

    private class Reply(val status: Int, val body: String)

    private val replies = LinkedBlockingQueue<(JsonObject) -> Reply>()
    private val rejected = Collections.synchronizedList(mutableListOf<String>())

    @Before fun open() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/messages") { exchange ->
            exchange.use {
                val body = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
                val problems = ToolPairing.problems(body.getValue("messages").jsonArray.map { it.jsonObject })
                val reply = if (problems.isNotEmpty()) {
                    rejected += problems
                    Reply(400, """{"type":"error","error":{"type":"invalid_request_error","message":"unpaired"}}""")
                } else (replies.poll() ?: { request: JsonObject -> stream(request, Text("Okay.")) })(body)
                val data = reply.body.encodeToByteArray()
                exchange.responseHeaders.add("Content-Type",
                    if (reply.status == 200) "text/event-stream" else "application/json")
                exchange.responseHeaders.add("request-id", "req_fixture")
                exchange.sendResponseHeaders(reply.status, data.size.toLong())
                exchange.responseBody.write(data)
            }
        }
        server.start()
    }

    @After fun close() = server.stop(0)

    @Test fun `CL-08a random in-chat sessions never save or replay an unpaired tool call`() {
        for (seed in 1..60) Session(seed).run()
    }

    private inner class Session(private val seed: Int) {
        private val rng = Random(seed)
        private val context = RuntimeEnvironment.getApplication()
        private val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).build()
        private val dao = db.dayDao()
        private val photos = PhotoStore(context)
        private val replay = DayChatReplay(db, dao, photos) { true }
        private val chat = DayChatRepository(db, photos, ClaudeService(
            loadTool = { File("src/main/assets/$it.json").readText() },
            connect = { token, purpose -> ClaudeService.client(token, purpose, "http://127.0.0.1:${server.address.port}") },
        ), HealthConnectGateway(context))
        private val log = mutableListOf<String>()
        private var calls = 0

        fun run() = runBlocking {
            try {
                repeat(24) { step ->
                    val op = pick()
                    log += "$step:$op"
                    runCatching { perform(op) }.onFailure { log += "  threw ${it::class.simpleName}" }
                    replies.clear()
                    check(step)
                }
            } finally {
                db.close()
            }
        }

        private fun pick(): String = listOf(
            "text", "text", "text", "photo", "photo", "chosen", "barcode", "quick", "logAgain",
            "confirm", "confirm", "discard", "fail", "stop", "retry", "retry", "drop", "dropPhoto",
        ).random(rng)

        private suspend fun perform(op: String) {
            when (op) {
                "text" -> ai(chat.startTurn(chatId, date, "Invented meal ${rng.nextInt(100)}", emptyList(), now), 0)
                "photo" -> {
                    val file = File(context.cacheDir, "fixture-${RecordIds.new()}.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
                    ai(chat.startTurn(chatId, date, "Dinner\nInvented curry\n2 invented rotis", listOf(file), now), 1)
                }
                "chosen" -> chat.saveChosenFood(chatId, date, food(if (rng.nextBoolean()) "manual" else "my_food"), settings, now)
                "barcode" -> chat.saveBarcodeProposal(chatId, date, food("barcode"), settings, now)
                "quick" -> chat.saveLocalTurn(chatId, date, "Invented snack", QuickRead(listOf(
                    QuickItem.Food("Invented snack", 100.0, "g", MealType.fromKey("lunch"),
                        mapOf("kcal" to 100.0, "protein_g" to 5.0, "carbs_g" to 11.0, "fat_g" to 4.0))), true), settings, now)
                "logAgain" -> dao.entries(date.toString()).filter { it.isLogged() }.randomOrNull(rng)?.let {
                    chat.logAgain(chatId, date, listOf(it.id), emptyList(), now)
                }
                "confirm" -> dao.entries(date.toString()).filter { it.status == "proposed" }.takeIf { it.isNotEmpty() }?.let { rows ->
                    dao.updateEntries(rows.map { it.copy(status = "confirmed") })
                }
                "discard" -> dao.entries(date.toString()).filter { it.status == "proposed" }.mapNotNull { it.proposal_message_id }
                    .randomOrNull(rng)?.let { dao.discardProposal(it); dao.resolveProposal(it, "user_discarded") }
                "fail" -> {
                    replies += { Reply(529, """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""") }
                    val id = chat.startTurn(chatId, date, "Invented soup", emptyList(), now)
                    runCatching { chat.complete(chatId, id, key, settings, now, onText = {}) }
                        .onFailure { dao.failReply(id, "overloaded") }
                }
                "stop" -> chat.stopTurn(chat.startTurn(chatId, date, "Invented tea", emptyList(), now), "Let me")
                "retry" -> waiting()?.let { ai(it.id, it.imagePaths().size, retry = true) }
                "drop" -> waiting()?.let { chat.discardUnanswered(chatId, it.id) }
                "dropPhoto" -> dao.messages(chatId).flatMap { it.imagePaths() }.randomOrNull(rng)?.let { photos.file(it).delete() }
            }
        }

        private suspend fun waiting() = dao.messages(chatId).filter { it.awaiting_reply }.randomOrNull(rng)

        /** One Claude answer of a random shape, possibly over several requests in the same turn. */
        private suspend fun ai(id: String, photoCount: Int, retry: Boolean = false) {
            val shape = listOf("text", "proposal", "proposalOnly", "lookup", "choice", "empty", "corrected", "overloaded", "cut", "refused").random(rng)
            log += "  reply:$shape"
            fun id() = "toolu_fixture_${seed}_${++calls}"
            when (shape) {
                "text" -> replies += { stream(it, Text("Noted.")) }
                "proposal" -> replies += { stream(it, Text("Here it is."), proposal(id())) }
                "proposalOnly" -> replies += { stream(it, proposal(id())) }
                "lookup" -> {
                    replies += { stream(it, Text("Let me check."), Call(id(), "search_my_foods", """{"query":"invented"}""")) }
                    replies += { stream(it, Text("Here it is."), proposal(id())) }
                }
                "choice" -> replies += { stream(it, Call(id(), "ask_choice",
                    """{"question":"Which size?","multi":false,"options":[{"label":"Small","value":"small"},{"label":"Large","value":"large"}]}""")) }
                "empty" -> replies += { stream(it) }
                "corrected" -> {
                    replies += { stream(it, proposal(id(), kcal = -5)) }
                    replies += { stream(it, proposal(id())) }
                }
                // A reply that ends early after a lookup keeps no content of its own.
                "cut" -> {
                    replies += { stream(it, Call(id(), "search_my_foods", """{"query":"invented"}""")) }
                    replies += { stream(it, Text("Here is a long"), stop = "max_tokens") }
                }
                "refused" -> replies += { stream(it, Text("I can't"), stop = "refusal") }
                "overloaded" -> replies += { Reply(529, """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""") }
            }
            val failure = runCatching {
                chat.complete(chatId, id, key, settings, now, onText = {}, explicitRetry = retry,
                    preflightReads = List(photoCount) { null }, preflightDecoded = List(photoCount) { emptySet() })
            }.fold({ it }, { "provider" })
            if (failure != null) {
                log += "  failed:$failure"
                if (dao.message(id)?.awaiting_reply == true) dao.failReply(id, failure)
            }
        }

        private suspend fun check(step: Int) {
            val stored = dao.messages(chatId).filterNot { it.awaiting_reply || it.api_content == "[]" }
            val savedProblems = ToolPairing.problems(stored.map { message ->
                buildJsonObject { put("role", message.role); put("content", Json.parseToJsonElement(message.api_content)) }
            })
            val replayed = replay.replay(stored, settings.photoDays).map { Json.parseToJsonElement(it.json).jsonObject }
            val replayProblems = ToolPairing.problems(replayed)
            if (savedProblems.isNotEmpty() || replayProblems.isNotEmpty() || rejected.isNotEmpty()) {
                fail("seed $seed step $step\nsaved: $savedProblems\nreplayed: $replayProblems\nsent: $rejected\n" +
                    log.joinToString("\n") + "\n" + stored.joinToString("\n") { m ->
                        "${m.role} ${m.text?.take(30)} ${shape(m.api_content)}"
                    })
            }
        }
    }

    /** Block types and tool ids only, so a failure names the shape without any content. */
    private fun shape(content: String): String = Json.parseToJsonElement(content).jsonArray.joinToString(",") { block ->
        val obj = block.jsonObject
        val type = obj["type"]?.jsonPrimitive?.content
        val id = (obj["id"] ?: obj["tool_use_id"])?.jsonPrimitive?.content
        if (id == null) type.orEmpty() else "$type:$id"
    }

    private fun food(source: String): FoodEntry {
        val time = now.toInstant().toEpochMilli() - 3_600_000
        return FoodEntry(id = RecordIds.new(), date = date.toString(), eaten_at = time, eaten_at_offset = 0, meal_type = "lunch",
            name = "Invented ${source.replace('_', ' ')} food", brand = null, quantity = 1.0, unit = "bowl", kcal = 150.0,
            protein_g = 6.0, carbs_g = 20.0, fat_g = 4.0, fiber_g = null, nutrients = "{}", confidence = "high", note = null,
            proposal_message_id = null, created_at = time, updated_at = time, source = source,
            my_food_id = if (source == "my_food") "food-1" else null)
    }

    private sealed interface Block
    private class Text(val value: String) : Block
    private class Call(val id: String, val name: String, val input: String) : Block

    private fun proposal(id: String, kcal: Int = 205) = Call(id, "propose_food_entries",
        """{"items":[{"name":"Invented curry","quantity":1,"unit":"bowl","meal_type":"dinner",""" +
            """"kcal":$kcal,"protein_g":10,"carbs_g":30,"fat_g":5,"fiber_g":null,"extra_nutrients":[],"confidence":"medium",""" +
            """"my_food_id":null,"eaten_at_local":null,"note":null,"food_date":null,"brand":null,"product_size":null,""" +
            """"replaces_entry_id":null}],"drinks":[],"replaces_open_proposal":false}""")

    /** A streamed reply in the API's event format, for the model the request named. */
    private fun stream(request: JsonObject, vararg blocks: Block, stop: String? = null): Reply {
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
        val reason = stop ?: if (blocks.any { it is Call }) "tool_use" else "end_turn"
        events += """{"type":"message_delta","delta":{"stop_reason":"$reason","stop_sequence":null},"usage":{"output_tokens":12}}"""
        events += """{"type":"message_stop"}"""
        return Reply(200, events.joinToString("") {
            "event: ${Json.parseToJsonElement(it).jsonObject.getValue("type").jsonPrimitive.content}\ndata: $it\n\n"
        })
    }
}
