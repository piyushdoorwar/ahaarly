package com.piyushdoorwar.ahaarly.claude

import com.piyushdoorwar.ahaarly.core.chat.RequestPlan

import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ChatPayload
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeServiceTest {
    @Test fun `CL-19 baseline and candidate isolate client lifecycle across turns`() = runBlocking {
        val opened = AtomicInteger()
        val closed = AtomicInteger()
        val requestIds = LinkedBlockingQueue<String>()
        val purposes = LinkedBlockingQueue<String>()
        withServer("/v1/messages", contentType = "text/event-stream",
            response = { _, _ -> streamFixture() },
            onConnect = { opened.incrementAndGet() }, onClose = { closed.incrementAndGet() },
            onRequest = { exchange ->
                requestIds.add(exchange.requestHeaders.getFirst("Ahaarly-Request-Id").orEmpty())
                purposes.add(exchange.requestHeaders.getFirst("Ahaarly-Purpose").orEmpty())
            },
        ) { service ->
            val route = ModelRouting.chat(newPhotos = false)
            val turns = listOf(JsonObjectMessage("""{"role":"user","content":"Invented meal"}"""))
            service.withTurnClient("fixture") {
                repeat(2) { service.reply("fixture", route, turns) }
            }
            assertEquals(2, opened.get())
            assertEquals(2, closed.get())
            service.withTurnClient("fixture", reuse = true) {
                service.reply("fixture", route, turns, purpose = "chat")
                service.reply("fixture", route, turns, purpose = "chat_label_text")
                assertEquals(3, opened.get())
                assertEquals(2, closed.get())
                service.reply("different-fixture", route, turns)
                assertEquals(4, opened.get())
                assertEquals(3, closed.get())
            }
            assertEquals(4, closed.get())
            service.withTurnClient("fixture", reuse = true) {
                service.reply("fixture", route, turns)
            }
            assertEquals(5, opened.get())
            assertEquals(5, closed.get())
            // HA-10 + CL-19: every HTTP request gets a distinct UUID even on a reused client,
            // and each call carries its own Ahaarly-Purpose header.
            val ids = List(6) { requireNotNull(requestIds.poll(5, TimeUnit.SECONDS)) }
            ids.forEach { java.util.UUID.fromString(it) }
            assertEquals(6, ids.toSet().size)
            val seenPurposes = List(6) { requireNotNull(purposes.poll(5, TimeUnit.SECONDS)) }
            assertEquals(listOf("chat", "chat", "chat", "chat_label_text", "chat", "chat"), seenPurposes)
        }
    }

    @Test fun `CL-19 closes on failure and Stop and permits a fresh explicit retry`() = runBlocking {
        val opened = AtomicInteger()
        val closed = AtomicInteger()
        val calls = AtomicInteger()
        withServer("/v1/messages", contentType = "text/event-stream",
            response = { _, _ ->
                if (calls.incrementAndGet() == 2) streamFixture().substringBefore("event: message_stop")
                else streamFixture()
            },
            onConnect = { opened.incrementAndGet() }, onClose = { closed.incrementAndGet() },
        ) { service ->
            val route = ModelRouting.chat(newPhotos = false)
            val turns = listOf(JsonObjectMessage("""{"role":"user","content":"Invented meal"}"""))
            val error = runCatching {
                service.withTurnClient("fixture", reuse = true) {
                    service.reply("fixture", route, turns)
                    service.reply("fixture", route, turns)
                }
            }.exceptionOrNull()
            assertTrue((error as ClaudeCallException).cause is InterruptedReply)
            assertEquals(1, opened.get())
            assertEquals(1, closed.get())
            val ready = CompletableDeferred<Unit>()
            val stopped = launch {
                service.withTurnClient("fixture", reuse = true) {
                    service.reply("fixture", route, turns)
                    ready.complete(Unit)
                    awaitCancellation()
                }
            }
            ready.await()
            stopped.cancelAndJoin()
            assertEquals(2, opened.get())
            assertEquals(2, closed.get())
            service.withTurnClient("fixture", reuse = true) {
                service.reply("fixture", route, turns)
            }
            assertEquals(3, opened.get())
            assertEquals(3, closed.get())
        }
    }

    @Test fun `UL-01 records a completed lookup before an interrupted follow-up`() = runBlocking {
        val calls = AtomicInteger()
        val lookup = streamFixture("get_food_log", "{}")
        val stoppedEarly = lookup.substringBefore("event: message_stop")
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, _ ->
            when (calls.incrementAndGet()) {
                1 -> lookup
                2 -> stoppedEarly
                else -> lookup.replace("\"stop_reason\":\"tool_use\"", "\"stop_reason\":\"max_tokens\"")
            }
        }) { service ->
            val route = ModelRouting.chat(newPhotos = false)
            val turns = listOf(JsonObjectMessage("""{"role":"user","content":"Describe today's invented log"}"""))
            val recorded = mutableListOf<ClaudeReply>()
            val capture: suspend (ClaudeReply) -> Unit = { recorded.add(it) }

            service.reply("fixture", route, turns, onComplete = capture)
            val failure = runCatching { service.reply("fixture", route, turns, onComplete = capture) }.exceptionOrNull()
            assertTrue((failure as ClaudeCallException).cause is InterruptedReply)
            assertEquals(listOf("tool_use"), recorded.map(ClaudeReply::stopReason))

            service.reply("fixture", route, turns, onComplete = capture)
            assertEquals(listOf("tool_use", "max_tokens"), recorded.map(ClaudeReply::stopReason))
            assertEquals(listOf(12L, 12L), recorded.map(ClaudeReply::outputTokens))
        }
    }

    @Test fun `LR-06 LR-08 SDK sends OCR text first and only attaches the explicitly requested image`() = runBlocking {
        val requests = LinkedBlockingQueue<String>()
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, exchange ->
            requests.add(exchange.requestBody.bufferedReader().use { it.readText() })
            streamFixture("request_label_photo", """{"reason":"Unclear carbs"}""")
        }) { service ->
            val text = JsonObjectMessage("""{"role":"user","content":[{"type":"text","text":"App withheld the label photo. Energy 100 kcal"}]}""")
            val first = service.reply("fixture", ModelRouting.chat(newPhotos = false), listOf(text),
                labelPhotoFallback = true)
            val initial = Json.parseToJsonElement(requireNotNull(requests.poll(5, TimeUnit.SECONDS))).jsonObject
            val initialTools = initial.getValue("tools").jsonArray.map { it.jsonObject }
            assertEquals("false", initialTools.single { it.getValue("name").jsonPrimitive.content == "request_label_photo" }
                .getValue("strict").jsonPrimitive.content)
            // LR-07a: the full set with both tools is refused by the API.
            assertEquals(RequestPlan.logToolNames - "get_week_digest" + "request_label_photo",
                initialTools.map { it.getValue("name").jsonPrimitive.content })
            assertTrue(initial.getValue("messages").jsonArray.single().jsonObject.getValue("content").jsonArray
                .none { it.jsonObject.getValue("type").jsonPrimitive.content == "image" })
            val prior = JsonObjectMessage("""{"role":"assistant","content":${first.blocks}}""")
            val fallback = JsonObjectMessage("""{"role":"user","content":[{"type":"tool_result","tool_use_id":"toolu_fixture","content":"Original attached"},{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"AA=="}}]}""")
            service.reply("fixture", ModelRouting.chat(newPhotos = true), listOf(text, prior, fallback),
                labelPhotoFallback = true)
            val second = Json.parseToJsonElement(requireNotNull(requests.poll(5, TimeUnit.SECONDS))).jsonObject
            val messages = second.getValue("messages").jsonArray
            assertEquals(initial.getValue("messages").jsonArray.single(), messages.first())
            assertTrue(messages.last().jsonObject.getValue("content").jsonArray
                .any { it.jsonObject.getValue("type").jsonPrimitive.content == "image" })
        }
    }

    @Test fun `CL-01 SDK sends image and tool blocks with stable cache controls and reports usage`() = runBlocking {
        val requests = LinkedBlockingQueue<Pair<String?, String>>()
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, exchange ->
            val body = exchange.requestBody.bufferedReader().use { it.readText() }
            requests.add(exchange.requestHeaders.getFirst("anthropic-beta") to body)
            streamFixture()
        }) { service ->
            val data = ModelRouting.chat(newPhotos = false)
            val turns = listOf(
                JsonObjectMessage("""{"role":"user","content":[{"type":"text","text":"An invented bowl"}]}"""),
                JsonObjectMessage("""{"role":"assistant","content":[{"type":"thinking","thinking":"example","signature":"fixture"},{"type":"tool_use","id":"toolu_earlier","name":"propose_food_entries","input":{"items":[]}}]}"""),
                JsonObjectMessage("""{"role":"user","content":[{"type":"tool_result","tool_use_id":"toolu_earlier","content":"{}"},{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"AA=="}}]}"""),
            )
            val deltas = mutableListOf<String>()
            val result = service.reply("fixture", data, turns, deltas::add)
            val (beta, encoded) = requireNotNull(requests.poll(5, TimeUnit.SECONDS))
            assertTrue(beta.orEmpty().contains("server-side-fallback-2026-07-01"))
            val body = Json.parseToJsonElement(encoded).jsonObject
            assertEquals("true", body.getValue("stream").jsonPrimitive.content)
            assertEquals(listOf("I can ", "estimate that."), deltas)
            assertEquals("default", body.getValue("fallbacks").jsonPrimitive.content)
            assertEquals("ephemeral", body.getValue("cache_control").jsonObject.getValue("type").jsonPrimitive.content)
            assertTrue("cache_control" in body.getValue("system").jsonArray[1].jsonObject)
            val tools = body.getValue("tools").jsonArray.map { it.jsonObject }
            assertEquals(RequestPlan.logToolNames.toSet(), tools.map { it.getValue("name").jsonPrimitive.content }.toSet())
            assertTrue(tools.filter { it.getValue("name").jsonPrimitive.content in setOf(
                "propose_food_entries",
            ) }.all { it.getValue("strict").jsonPrimitive.content == "true" })
            assertTrue(tools.filter { it.getValue("name").jsonPrimitive.content in setOf(
                "request_app_action", "ask_choice", "search_my_foods", "get_food_log", "get_health_data", "get_week_digest", "propose_meal_plan",
            ) }.all { it.getValue("strict").jsonPrimitive.content == "false" })
            assertEquals(Json.parseToJsonElement(turns[1].json), body.getValue("messages").jsonArray[1])
            assertEquals(Json.parseToJsonElement(turns[2].json), body.getValue("messages").jsonArray[2])
            assertEquals("tool_use", result.stopReason)
            assertEquals("propose_food_entries", result.blocks[1].jsonObject.getValue("name").jsonPrimitive.content)
            assertEquals(30L, result.inputTokens)
            assertEquals(12L, result.outputTokens)
            assertEquals(11L, result.cacheWrite)
            assertEquals(4L, result.cacheRead)
            assertEquals("req_fixture", result.requestId)
        }
    }

    @Test fun `chat streaming rejects a turn without a message stop for retry`() = runBlocking {
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, _ ->
            streamFixture().substringBefore("event: message_stop")
        }) { service ->
            val data = ModelRouting.chat(newPhotos = false)
            val turns = listOf(JsonObjectMessage("""{"role":"user","content":"An invented meal"}"""))
            val error = runCatching { service.reply("fixture", data, turns) }.exceptionOrNull()
            assertTrue((error as ClaudeCallException).cause is InterruptedReply)
            assertEquals(ClaudeFailure(null, "interrupted", "fast"), claudeFailure(error))
        }
    }

    @Test fun `food editor receives a draft with explicit zero and missing optional nutrients`() = runBlocking {
        val request = LinkedBlockingQueue<String>()
        val input = """{"name":"Invented cup","brand":null,"size":null,"aliases":[],"portion":1,"unit":"cup","equivalent_amount":85,"equivalent_unit":"g","values":[{"nutrient":"kcal","amount":120},{"nutrient":"protein_g","amount":0},{"nutrient":"carbs_g","amount":24},{"nutrient":"fat_g","amount":3}]}"""
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, exchange ->
            request.add(exchange.requestBody.bufferedReader().use { it.readText() })
            streamFixture("draft_my_food", input)
        }) { service ->
            val data = ModelRouting.chat(newPhotos = false)
            val result = service.foodReply("fixture", data, listOf(JsonObjectMessage("""{"role":"user","content":"An invented label"}"""))) {}
            val tools = Json.parseToJsonElement(requireNotNull(request.poll(5, TimeUnit.SECONDS))).jsonObject
                .getValue("tools").jsonArray.map { it.jsonObject }
            assertEquals(listOf("draft_my_food", "ask_choice", "request_label_photo"), tools.map { it.getValue("name").jsonPrimitive.content })
            // CL-05e: ask_choice shares its non-strict schema with the food chat.
            assertEquals(mapOf("draft_my_food" to "true", "ask_choice" to "false", "request_label_photo" to "true"),
                tools.associate { it.getValue("name").jsonPrimitive.content to it.getValue("strict").jsonPrimitive.content })
            val draft = ChatPayload.editorDraft(result.blocks[1].jsonObject.getValue("input").toString())
            assertEquals(0.0, requireNotNull(draft.nutrients["protein_g"]), 0.0)
            assertTrue("fiber_g" !in draft.nutrients)
            assertTrue(draft.issues().isEmpty())
        }
    }

    @Test fun `CL-12 a rejected request shows the API's own message`() = runBlocking {
        withServer("/v1/messages", status = 400, response = { _, _ ->
            """{"type":"error","error":{"type":"invalid_request_error","message":"messages.0.content.1: invented problem"}}"""
        }) { service ->
            val data = ModelRouting.chat(newPhotos = false)
            val error = runCatching {
                service.foodReply("fixture", data, listOf(JsonObjectMessage("""{"role":"user","content":"An invented label"}"""))) {}
            }.exceptionOrNull() as Exception
            assertEquals("Claude rejected the request (400): messages.0.content.1: invented problem", claudeError(error))
            assertEquals(ClaudeFailure(400, "invalid_request", "fast"), claudeFailure(error))
        }
    }

    @Test fun `spec 14 title uses the summary model at low effort with no tools`() = runBlocking {
        val request = LinkedBlockingQueue<String>()
        val requestHeaders = LinkedBlockingQueue<List<String>>()
        val sseTitle = listOf(
            """{"type":"message_start","message":{"id":"msg_title","type":"message","role":"assistant","model":"claude-haiku-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":20,"output_tokens":0}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Invented oat breakfast"}}""",
            """{"type":"content_block_stop","index":0}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn","stop_sequence":null},"usage":{"output_tokens":5}}""",
            """{"type":"message_stop"}""",
        ).joinToString("") { "event: ${Json.parseToJsonElement(it).jsonObject.getValue("type").jsonPrimitive.content}\ndata: $it\n\n" }
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, exchange ->
            request.add(exchange.requestBody.bufferedReader().use { it.readText() })
            sseTitle
        }, onRequest = { exchange ->
            requestHeaders.add(listOf(
                exchange.requestHeaders.getFirst("Authorization").orEmpty(),
                exchange.requestHeaders.getFirst("Ahaarly-Request-Id").orEmpty(),
                exchange.requestHeaders.getFirst("Ahaarly-Purpose").orEmpty(),
            ))
        }) { service ->
            val data = ModelRouting.title()
            val reply = service.title("fixture", data, "User: an invented oat bowl")
            val headers = requireNotNull(requestHeaders.poll(5, TimeUnit.SECONDS))
            assertEquals("Bearer fixture", headers[0])
            java.util.UUID.fromString(headers[1])
            assertEquals("title", headers[2])
            val body = Json.parseToJsonElement(requireNotNull(request.poll(5, TimeUnit.SECONDS))).jsonObject
            assertEquals("claude-haiku-5-5", body.getValue("model").jsonPrimitive.content)
            assertEquals("true", body.getValue("stream").jsonPrimitive.content)
            assertTrue("tools" !in body)
            assertEquals("low", body.getValue("output_config").jsonObject.getValue("effort").jsonPrimitive.content)
            assertEquals("Invented oat breakfast", reply.blocks[0].jsonObject.getValue("text").jsonPrimitive.content)
            assertEquals(5L, reply.outputTokens)
        }
    }

    @Test fun `PI-12 PI-13 each hosted AI request binds its own request id and carries the integrity headers`() = runBlocking {
        val begun = LinkedBlockingQueue<Pair<com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction, String?>>()
        val gate = object : com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate {
            override val enabled = true
            override fun begin(
                action: com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction, requestId: String?,
            ): com.piyushdoorwar.ahaarly.core.integrity.IntegrityAttempt {
                begun.add(action to requestId)
                return object : com.piyushdoorwar.ahaarly.core.integrity.IntegrityAttempt {
                    override suspend fun headers() = mapOf("Ahaarly-Integrity-Token" to "fixture-token-${requestId}",
                        "Ahaarly-Integrity-Ms" to "12")
                }
            }
        }
        val seen = LinkedBlockingQueue<List<String>>()
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, _ -> streamFixture() },
            onRequest = { exchange ->
                seen.add(listOf("Ahaarly-Request-Id", "Ahaarly-Integrity-Token", "Ahaarly-Integrity-Ms", "Ahaarly-Integrity-Error")
                    .map { exchange.requestHeaders.getFirst(it).orEmpty() })
            }, integrity = gate) { service ->
            val turns = listOf(JsonObjectMessage("""{"role":"user","content":"Invented meal"}"""))
            service.withTurnClient("fixture", reuse = true) {
                // PI-13: headers are per request, even on a reused client.
                repeat(2) { service.reply("fixture", ModelRouting.chat(newPhotos = false), turns) }
            }
            service.title("fixture", ModelRouting.title(), "User: an invented oat bowl")
            repeat(3) {
                val (action, id) = requireNotNull(begun.poll(5, TimeUnit.SECONDS))
                val headers = requireNotNull(seen.poll(5, TimeUnit.SECONDS))
                assertEquals(com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction.AI_REQUEST, action)
                assertEquals("the hashed id is the sent id", id, headers[0])
                java.util.UUID.fromString(headers[0])
                assertEquals("fixture-token-$id", headers[1])
                assertEquals("12", headers[2])
                assertEquals("", headers[3])
            }
        }
    }

    @Test fun `PI-01 without integrity no Ahaarly-Integrity header is sent`() = runBlocking {
        val names = LinkedBlockingQueue<Set<String>>()
        withServer("/v1/messages", contentType = "text/event-stream", response = { _, _ -> streamFixture() },
            onRequest = { exchange -> names.add(exchange.requestHeaders.keys.map { it.lowercase() }.toSet()) }) { service ->
            service.reply("fixture", ModelRouting.chat(newPhotos = false),
                listOf(JsonObjectMessage("""{"role":"user","content":"Invented meal"}""")))
            val sent = requireNotNull(names.poll(5, TimeUnit.SECONDS))
            assertTrue(sent.none { it.startsWith("ahaarly-integrity-") })
        }
    }

    /** CL-26: serves the fixture in pieces, with [between] written while the reply is quiet. */
    private suspend fun withSlowServer(idleMs: Long, pieces: List<String>, between: (java.io.OutputStream) -> Unit,
        requests: AtomicInteger = AtomicInteger(), check: suspend (ClaudeService) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/messages") { exchange ->
            requests.incrementAndGet()
            runCatching {
                exchange.responseHeaders.add("Content-Type", "text/event-stream")
                exchange.sendResponseHeaders(200, 0)
                pieces.forEachIndexed { i, piece ->
                    if (i > 0) between(exchange.responseBody)
                    exchange.responseBody.write(piece.encodeToByteArray())
                    exchange.responseBody.flush()
                }
                exchange.close()
            }
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        server.start()
        try {
            check(ClaudeService(loadTool = { File("src/main/assets/$it.json").readText() }, connect = { token, purpose ->
                ClaudeService.client(token, purpose, "http://127.0.0.1:${server.address.port}", idleMs = idleMs)
            }))
        } finally {
            server.stop(0)
        }
    }

    private val hello = listOf(JsonObjectMessage("""{"role":"user","content":"Invented meal"}"""))

    @Test fun `UC-28 with no network a message fails at once as network and sends nothing, then works again`() = runBlocking {
        var online = false
        var connected = 0
        val service = ClaudeService(loadTool = { File("src/main/assets/$it.json").readText() },
            connect = { _, _ -> connected++; error("connected") }, online = { online })
        suspend fun failure() = runCatching { service.reply("token", ModelRouting.chat(newPhotos = false), hello) }.exceptionOrNull()!!
        assertEquals("network", claudeFailure(failure()).reason)
        assertEquals(0, connected)
        online = true
        assertEquals("other", claudeFailure(failure()).reason)
        assertEquals(1, connected)
    }

    @Test fun `CL-26 a reply that goes silent ends as network, keeps its text and is not sent again`() = runBlocking {
        val whole = streamFixture()
        val cut = whole.indexOf("event: content_block_stop")
        val requests = AtomicInteger()
        withSlowServer(300, listOf(whole.take(cut), whole.drop(cut)), { Thread.sleep(3_000) }, requests) { service ->
            val shown = StringBuilder()
            val error = runCatching {
                service.reply("fixture", ModelRouting.chat(newPhotos = false), hello, onText = { shown.append(it) })
            }.exceptionOrNull()
            requireNotNull(error)
            assertEquals("network", claudeFailure(error).reason)
            assertTrue(stalledReply(error))
            assertEquals("I can estimate that.", shown.toString())
            assertEquals(1, requests.get())
        }
    }

    @Test fun `CL-26 bytes that only keep the connection alive count as arriving`() = runBlocking {
        val whole = streamFixture()
        val cut = whole.indexOf("event: content_block_stop")
        // Quiet for four times the limit, with a keep-alive well inside each limit.
        withSlowServer(600, listOf(whole.take(cut), whole.drop(cut)), { out ->
            repeat(12) { Thread.sleep(200); out.write("event: ping\ndata: {\"type\":\"ping\"}\n\n".encodeToByteArray()); out.flush() }
        }) { service ->
            assertEquals("tool_use", service.reply("fixture", ModelRouting.chat(newPhotos = false), hello).stopReason)
        }
    }

    @Test fun `CL-26 an ordinary failure is not taken for a silent reply`() {
        assertTrue(!stalledReply(ClaudeCallException(com.piyushdoorwar.ahaarly.core.chat.ModelTier.entries.first(), InterruptedReply())))
    }

    private suspend fun withServer(
        path: String,
        contentType: String = "application/json",
        status: Int = 200,
        response: (String, HttpExchange) -> String,
        onConnect: () -> Unit = {},
        onClose: () -> Unit = {},
        onRequest: (HttpExchange) -> Unit = {},
        integrity: com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate =
            com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate.None,
        check: suspend (ClaudeService) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext(path) { exchange ->
            exchange.use {
                onRequest(exchange)
                val data = response(exchange.requestMethod, exchange).encodeToByteArray()
                exchange.responseHeaders.add("Content-Type", contentType)
                exchange.responseHeaders.add("request-id", "req_fixture")
                exchange.sendResponseHeaders(status, data.size.toLong())
                exchange.responseBody.write(data)
            }
        }
        server.start()
        try {
            val service = ClaudeService(
                loadTool = { File("src/main/assets/$it.json").readText() },
                connect = { token, purpose ->
                    onConnect()
                    ClaudeService.client(token, purpose, "http://127.0.0.1:${server.address.port}")
                },
                closeStreamingClient = { client ->
                    client.close()
                    onClose()
                },
                integrity = integrity,
            )
            check(service)
        } finally {
            server.stop(0)
        }
    }

    private fun streamFixture(name: String = "propose_food_entries", input: String = """{"items":[]}"""): String = listOf(
        """{"type":"message_start","message":{"id":"msg_fixture","type":"message","role":"assistant","model":"claude-sonnet-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":30,"output_tokens":0,"cache_creation_input_tokens":11,"cache_read_input_tokens":4}}}""",
        """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
        """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"I can "}}""",
        """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"estimate that."}}""",
        """{"type":"content_block_stop","index":0}""",
        """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"toolu_fixture","name":"$name","input":{}}}""",
        """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":${Json.encodeToString(input)}}}""",
        """{"type":"content_block_stop","index":1}""",
        """{"type":"message_delta","delta":{"stop_reason":"tool_use","stop_sequence":null},"usage":{"output_tokens":12}}""",
        """{"type":"message_stop"}""",
    ).joinToString("") { "event: ${Json.parseToJsonElement(it).jsonObject.getValue("type").jsonPrimitive.content}\ndata: $it\n\n" }
}
