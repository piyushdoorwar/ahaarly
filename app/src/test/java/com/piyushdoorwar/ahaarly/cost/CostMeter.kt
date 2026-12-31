package com.piyushdoorwar.ahaarly.cost

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.util.Collections
import kotlinx.serialization.json.*

/**
 * Spec 46: a loopback relay between the app's own Claude client and the upstream. The app builds
 * every request (CM-01); the relay only counts usage, holds the spend cap (CM-08), adds the cache
 * markers (CM-06) and, for S5, spoils a first try's tool input. Bodies stay in memory: nothing
 * here prints or writes a body, header, key or token (CM-02, CM-04).
 */
class Upstream(
    /** Proxy: `https://<site>/api/ai`. Direct: `https://api.anthropic.com`. */
    val base: String,
    private val authHeader: Pair<String, String>,
    val hosted: Boolean,
    /** HA-15, only for the proxy: where charged micro-credits are read. */
    val summaryUrl: String? = null,
) {
    fun open(url: String, method: String = "GET"): HttpURLConnection =
        (URI(url).toURL().openConnection() as HttpURLConnection).also {
            it.requestMethod = method
            it.connectTimeout = 30_000
            it.readTimeout = 300_000
            it.instanceFollowRedirects = false
            it.setRequestProperty(authHeader.first, authHeader.second)
            it.setRequestProperty("User-Agent", "Ahaarly-cost-measurement")
        }

    companion object {
        fun proxy(site: String, session: String) =
            Upstream("$site/api/ai", "Authorization" to "Bearer $session", true, "$site/api/credits")
        fun direct(key: String, base: String = "https://api.anthropic.com") = Upstream(base, "x-api-key" to key, false)
    }
}

/** One request and what it cost. [usd] is null when the usage or the served model's price is unknown. */
data class Call(
    val requestId: String?, val requestModel: String, val servedModel: String, val tokens: TokenCounts,
    val stopReason: String?, val elapsedMs: Long, val usd: BigDecimal?, val tools: List<String>,
    var chargedMicro: Long? = null, val effort: String? = null,
)

enum class Marker { NONE, INSTRUCTIONS, PROFILE }

class CostMeter(
    private val upstream: Upstream?,
    private val table: PriceTable,
    private val cap: BigDecimal = BigDecimal("3"),
    private val minIntervalMs: Long = 0,
    /** Answers locally instead of forwarding: used to capture a request without spending. */
    private val canned: ((JsonObject) -> String)? = null,
    /** MR-11: the most a request can cost; it is refused when that could pass the cap. */
    private val reserve: (JsonObject) -> BigDecimal = { BigDecimal.ZERO },
) : AutoCloseable {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val calls = Collections.synchronizedList(mutableListOf<Call>())
    private var lastSent = 0L
    private var spoiled = 0

    var marker = Marker.NONE
    var markerText = ""
    /** S5: spoil the tool input of replies until the app makes its second try, at high effort (MR-05, MR-13). */
    var forceRejections = false
    var spent: BigDecimal = BigDecimal.ZERO
        private set
    /** A fixed category that stops the whole run: "spend_cap", "credits_or_limit" or "cost_unknown". */
    var stopped: String? = null
        private set
    /** MR-11: refuse a request to any other model, unsent; [refusedModel] then says that it happened. */
    var onlyModel: String? = null
    var refusedModel = false
    /** The provider's refusals and lost replies; a refusal's body is never kept. */
    var lastErrorStatus: Int? = null
        private set
    var errorCount = 0
        private set
    var requestCount = 0
        private set
    var lastBody: JsonObject? = null
        private set

    val url: String get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { exchange -> exchange.use(::handle) }
        server.start()
    }

    fun begin() = calls.clear()
    fun end(): List<Call> = calls.toList()
    override fun close() = server.stop(0)

    private fun handle(exchange: HttpExchange) {
        requestCount++
        val body = mark(Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject)
        lastBody = body
        canned?.let { return reply(exchange, 200, "text/event-stream", it(body).encodeToByteArray()) }
        val target = requireNotNull(upstream)
        if (onlyModel != null && body.string("model") != onlyModel) {
            refusedModel = true
            return reply(exchange, 400, "application/json", REFUSED)
        }
        if (spent >= cap || spent + reserve(body) > cap) stopped = "spend_cap"
        if (stopped != null) return reply(exchange, 402, "application/json", REFUSED)
        pace()
        val started = System.nanoTime()
        val connection = target.open(target.base + exchange.requestURI.toString(), "POST")
        connection.doOutput = true
        exchange.requestHeaders.forEach { (name, values) ->
            val lower = name.lowercase()
            if (lower == "content-type" || lower == "anthropic-version" || lower == "anthropic-beta" ||
                target.hosted && (lower.startsWith("ahaarly-") || lower.startsWith("x-ahaarly-"))
            ) connection.setRequestProperty(name, values.joinToString(","))
        }
        val status: Int
        val data: ByteArray
        try {
            connection.outputStream.use { it.write(body.toString().encodeToByteArray()) }
            status = connection.responseCode
            data = (if (status in 200..299) connection.inputStream else connection.errorStream)?.use { it.readBytes() }
                ?: ByteArray(0)
        } catch (e: IOException) {
            // It may have been billed: count the most it can have cost.
            errorCount++
            spent += reserve(body)
            throw e
        }
        val elapsed = (System.nanoTime() - started) / 1_000_000
        if (status == 402 || status == 429) stopped = "credits_or_limit"
        if (status !in 200..299) { lastErrorStatus = status; errorCount++ }
        if (status !in 200..299) return reply(exchange, status, "application/json", data)
        var text = data.decodeToString()
        val requestModel = body["model"]!!.jsonPrimitive.content
        val requestId = exchange.requestHeaders.getFirst("Ahaarly-Request-Id")
        val call = read(text, requestId, requestModel, elapsed)
            .copy(effort = (body["output_config"] as? JsonObject)?.string("effort"))
        calls += call
        val usd = call.usd
        if (usd == null) stopped = "cost_unknown" else spent += usd
        if (forceRejections && call.effort != "high" && call.tools.isNotEmpty()) text = spoil(text)
        reply(exchange, status, connection.contentType ?: "text/event-stream", text.encodeToByteArray())
    }

    private fun reply(exchange: HttpExchange, status: Int, type: String, data: ByteArray) {
        exchange.responseHeaders.add("Content-Type", type)
        exchange.sendResponseHeaders(status, if (data.isEmpty()) -1 else data.size.toLong())
        if (data.isNotEmpty()) exchange.responseBody.write(data)
    }

    private fun pace() {
        val wait = lastSent + minIntervalMs - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
        lastSent = System.currentTimeMillis()
    }

    /** CM-06: an invented line at the start of the instruction or profile block of a block-form system. */
    private fun mark(body: JsonObject): JsonObject {
        val index = when (marker) { Marker.NONE -> return body; Marker.INSTRUCTIONS -> 0; Marker.PROFILE -> 1 }
        val system = body["system"] as? JsonArray ?: return body
        if (system.size <= index) return body
        val blocks = system.mapIndexed { i, block ->
            if (i != index) block else JsonObject(block.jsonObject +
                ("text" to JsonPrimitive("Measurement marker $markerText.\n" + block.jsonObject["text"]!!.jsonPrimitive.content)))
        }
        return JsonObject(body + ("system" to JsonArray(blocks)))
    }

    private fun events(stream: String): List<JsonObject> = stream.lineSequence()
        .filter { it.startsWith("data:") }
        .mapNotNull { runCatching { Json.parseToJsonElement(it.removePrefix("data:").trim()).jsonObject }.getOrNull() }
        .toList()

    private fun read(stream: String, requestId: String?, requestModel: String, elapsed: Long): Call {
        val usage = mutableMapOf<String, JsonElement>()
        var served = ""
        var stop: String? = null
        var finished = false
        val tools = mutableListOf<String>()
        for (event in events(stream)) {
            when (event.string("type")) {
                "message_start" -> event["message"]?.jsonObject?.let { message ->
                    served = message.string("model").orEmpty()
                    (message["usage"] as? JsonObject)?.forEach { (key, value) -> if (value != JsonNull) usage[key] = value }
                }
                "message_delta" -> {
                    stop = (event["delta"] as? JsonObject)?.string("stop_reason") ?: stop
                    (event["usage"] as? JsonObject)?.forEach { (key, value) -> if (value != JsonNull) usage[key] = value }
                }
                "content_block_start" -> (event["content_block"] as? JsonObject)
                    ?.takeIf { it.string("type") == "tool_use" }?.string("name")?.let { tools += it }
                "message_stop" -> finished = true
            }
        }
        fun JsonElement?.count() = (this as? JsonPrimitive)?.longOrNull ?: 0L
        val split = usage["cache_creation"] as? JsonObject
        val written = usage["cache_creation_input_tokens"].count()
        val oneHour = split?.get("ephemeral_1h_input_tokens").count()
        val tokens = TokenCounts(
            input = usage["input_tokens"].count(),
            cacheWrite5m = (written - oneHour).coerceAtLeast(0),
            cacheWrite1h = oneHour,
            cacheRead = usage["cache_read_input_tokens"].count(),
            output = usage["output_tokens"].count(),
            searches = (usage["server_tool_use"] as? JsonObject)?.get("web_search_requests").count(),
        )
        val priced = if (served in table.models) served else requestModel.takeIf { served.startsWith(it) }
        val usd = if (finished && priced != null && usage.isNotEmpty()) CostMath.usd(priced, tokens, table) else null
        return Call(requestId, requestModel, priced ?: "unpriced", tokens, stop, elapsed, usd, tools)
    }

    /** Replaces each tool call's input with a different unusable one, so the app's own checks reject it. */
    private fun spoil(stream: String): String {
        val tools = mutableSetOf<Int>()
        return stream.split("\n\n").flatMap { chunk ->
            val event = events(chunk).firstOrNull() ?: return@flatMap listOf(chunk)
            val index = (event["index"] as? JsonPrimitive)?.intOrNull
            when {
                event.string("type") == "content_block_start" &&
                    (event["content_block"] as? JsonObject)?.string("type") == "tool_use" && index != null -> {
                    tools += index
                    val delta = buildJsonObject {
                        put("type", "content_block_delta")
                        put("index", index)
                        putJsonObject("delta") {
                            put("type", "input_json_delta")
                            put("partial_json", "{\"forced_rejection\":${++spoiled}}")
                        }
                    }
                    listOf(chunk, "event: content_block_delta\ndata: $delta")
                }
                index in tools && (event["delta"] as? JsonObject)?.string("type") == "input_json_delta" -> emptyList()
                else -> listOf(chunk)
            }
        }.joinToString("\n\n")
    }

    /** HA-15: fills in what the proxy charged for each request. Settlement can trail the reply. */
    fun charges(actions: List<Call>, attempts: Int = 5) {
        val source = upstream?.takeIf { it.summaryUrl != null } ?: return
        repeat(attempts) { attempt ->
            if (actions.none { it.chargedMicro == null }) return
            if (attempt > 0) Thread.sleep(1_000)
            val recent = summary()?.get("recentRequests") as? JsonArray ?: return@repeat
            val byId = recent.map { it.jsonObject }.associateBy { it.string("requestId")?.lowercase() }
            actions.forEach { call ->
                call.chargedMicro = (byId[call.requestId?.lowercase()]?.get("chargedMicro") as? JsonPrimitive)?.longOrNull
            }
        }
    }

    fun summary(): JsonObject? {
        val source = upstream ?: return null
        val url = source.summaryUrl ?: return null
        pace()
        return runCatching {
            val connection = source.open(url)
            if (connection.responseCode != 200) return null
            Json.parseToJsonElement(connection.inputStream.use { it.readBytes() }.decodeToString()).jsonObject
        }.getOrNull()
    }

    private companion object {
        val REFUSED = """{"type":"error","error":{"type":"invalid_request_error","message":"measurement stopped"}}"""
            .encodeToByteArray()
    }
}

internal fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
