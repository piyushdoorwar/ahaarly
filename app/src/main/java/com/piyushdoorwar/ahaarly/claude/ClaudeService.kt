package com.piyushdoorwar.ahaarly.claude

import com.piyushdoorwar.ahaarly.core.lookup.WebSearch
import com.piyushdoorwar.ahaarly.data.hasNetwork
import android.content.Context
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.LogLevel
import com.anthropic.core.Timeout
import com.anthropic.core.jsonMapper
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaFallbacksParam
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.BetaToolChoiceAuto
import com.anthropic.models.beta.messages.BetaToolUnion
import com.piyushdoorwar.ahaarly.core.barcode.CitedProductSearch
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.anthropic.models.beta.messages.MessageCreateParams
import com.piyushdoorwar.ahaarly.core.chat.ChatTitle
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.chat.PROMPT_VERSION
import com.piyushdoorwar.ahaarly.core.chat.ReplyLimit
import com.piyushdoorwar.ahaarly.core.chat.ReplyPatience
import com.piyushdoorwar.ahaarly.core.chat.ModelTier
import com.piyushdoorwar.ahaarly.core.chat.Route
import com.piyushdoorwar.ahaarly.core.telemetry.ClaudeErrorReason
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityAttempt
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.SocketTimeoutException
import java.time.Duration
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

data class ClaudeReply(
    val stopReason: String?,
    val blocks: JsonArray,
    val model: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val cacheWrite: Long,
    val cacheRead: Long,
    val requestId: String?,
    val promptVersion: String = PROMPT_VERSION,
)

class ClaudeService internal constructor(
    private val loadTool: (String) -> String,
    private val connect: (String, String) -> AnthropicClient,
    private val closeStreamingClient: (AnthropicClient) -> Unit = { it.close() },
    /** PI-03, PI-13: integrity headers go on each request, never on the shared client. */
    private val integrity: IntegrityGate = IntegrityGate.None,
    /** UC-28: with no network at all a call fails at once, before any request or integrity check. */
    private val online: () -> Boolean = { true },
) {
    constructor(context: Context) : this(context, IntegrityGate.None)

    constructor(context: Context, integrity: IntegrityGate) : this(
        loadTool = { name -> context.assets.open("$name.json").bufferedReader().use { it.readText() } },
        connect = { token, purpose ->
            val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            client(token, purpose, appVersion = version)
        },
        integrity = integrity,
        online = { hasNetwork(context) },
    )

    internal constructor(
        loadTool: (String) -> String,
        connect: (String) -> AnthropicClient,
        closeStreamingClient: (AnthropicClient) -> Unit = { it.close() },
    ) : this(loadTool, { token, _ -> connect(token) }, closeStreamingClient)

    /**
     * HA-10, PI-12, PI-13: one UUID per HTTP attempt, sent as `Ahaarly-Request-Id` and bound into
     * the integrity token's request hash. The token request starts here, before the request is built.
     */
    private class AiRequestId(val value: String, val integrity: IntegrityAttempt)

    private fun newAiRequestId(): AiRequestId {
        val id = java.util.UUID.randomUUID().toString()
        return AiRequestId(id, integrity.begin(IntegrityAction.AI_REQUEST, id))
    }

    /** PI-13, PI-14: waits at most `aiWaitMs`, then adds the integrity headers (none when `Off`). */
    private suspend fun MessageCreateParams.Builder.integrityHeaders(id: AiRequestId): MessageCreateParams.Builder =
        apply { id.integrity.headers().forEach { (name, value) -> putAdditionalHeader(name, value) } }

    companion object {
        internal const val DEFAULT_PURPOSE = "chat"

        /** The client sends the Ahaarly session only to the hosted proxy, never to Anthropic. */
        internal fun client(
            sessionToken: String,
            purpose: String = DEFAULT_PURPOSE,
            baseUrl: String = "${AuthConfig.BASE_URL}/api/ai",
            appVersion: String? = null,
            idleMs: Long = ReplyPatience.IDLE_MS,
        ): AnthropicClient = AnthropicOkHttpClient.builder()
            .baseUrl(baseUrl)
            .authToken(sessionToken)
            .apply {
                if (!appVersion.isNullOrBlank()) {
                    putHeader("X-Ahaarly-Version", appVersion)
                    putHeader("User-Agent", "Ahaarly/$appVersion")
                }
            }
            .maxRetries(0)
            // CL-26: a socket limit counts every byte, so a keep-alive resets it; the whole turn has its own limit.
            .timeout(Timeout.builder().connect(Duration.ofMillis(idleMs)).read(Duration.ofMillis(idleMs))
                .write(Duration.ofMillis(idleMs)).build())
            .logLevel(LogLevel.OFF)
            .build()
    }

    // CL-19: the opt-in experiment owns a client only for this sequential chat turn.
    // A different service or credential always uses the normal per-call path.
    private class TurnClient(val owner: ClaudeService, val credential: String) :
        AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<TurnClient>
        var client: AnthropicClient? = null
    }

    internal suspend fun <T> withTurnClient(sessionToken: String, reuse: Boolean = false, block: suspend () -> T): T {
        // Keep the existing production baseline until lifecycle and latency acceptance.
        if (!reuse) return block()
        val scope = TurnClient(this, sessionToken)
        try {
            return withContext(scope) { block() }
        } finally {
            // Stop/cancellation must not prevent closing an acquired client.
            withContext(NonCancellable + Dispatchers.IO) {
                scope.client?.let(closeStreamingClient)
                scope.client = null
            }
        }
    }

    private val mapper by lazy { jsonMapper() }
    private fun tool(name: String) = mapper.readValue(RequestPlan.toolSchema(loadTool(name)), BetaToolUnion::class.java)
    private val logTools by lazy { RequestPlan.logToolNames.map(::tool) }
    private val editorTools by lazy { RequestPlan.editorToolNames.map(::tool) }
    // CL-05f: the food proposal is the only strict grammar in a food-chat request.
    private val labelChatTools by lazy {
        RequestPlan.labelLogToolNames.map { name ->
            if (name != RequestPlan.LABEL_PHOTO_TOOL) tool(name)
            else mapper.readValue(RequestPlan.labelPhotoChatSchema(loadTool(name)), BetaToolUnion::class.java)
        }
    }

    suspend fun reply(
        sessionToken: String,
        route: Route,
        messages: List<JsonObjectMessage>,
        onText: (String) -> Unit = {},
        system: JsonArray = RequestPlan.system(),
        labelPhotoFallback: Boolean = false,
        purpose: String = DEFAULT_PURPOSE,
        maxTokens: Long = ReplyLimit.TEXT,
        onComplete: suspend (ClaudeReply) -> Unit = {},
    ): ClaudeReply = tagged(route) { streamingReply(sessionToken, route, messages, onText, system,
        if (labelPhotoFallback) labelChatTools else logTools, purpose, maxTokens, onComplete) }

    suspend fun foodReply(
        sessionToken: String, route: Route, messages: List<JsonObjectMessage>,
        purpose: String = "my_food", maxTokens: Long = ReplyLimit.TEXT,
        onComplete: suspend (ClaudeReply) -> Unit = {}, onText: (String) -> Unit,
    ) = tagged(route) { streamingReply(sessionToken, route, messages, onText, RequestPlan.foodEditorSystem(), editorTools, purpose, maxTokens, onComplete) }

    /** MP-62/63: the planner chat is one isolated call with one tool; the food chat is never attached. */
    internal suspend fun plan(sessionToken: String, route: Route, system: String, userMessage: String,
        followUp: List<JsonObjectMessage> = emptyList(),
        onComplete: suspend (ClaudeReply) -> Unit = {}): ClaudeReply = tagged(route) {
        withContext(Dispatchers.IO) {
            val requestId = newAiRequestId()
            val params = MessageCreateParams.builder()
                .putAdditionalHeader("Ahaarly-Request-Id", requestId.value)
                .putAdditionalHeader("Ahaarly-Purpose", DEFAULT_PURPOSE)
                .model(route.model)
                // CL-04: a full day plus thinking does not fit in less.
                .maxTokens(ReplyLimit.TEXT)
                .system(system)
                .addUserMessage(userMessage)
                // MP-84: the one fix request carries the first answer and its tool result.
                .apply { followUp.forEach { addMessage(mapper.readValue(it.json, BetaMessageParam::class.java)) } }
                .tools(listOf(tool("planner_meal_plan")))
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(route.effort)).build())
                .integrityHeaders(requestId)
                .build()
            val client = connect(sessionToken, DEFAULT_PURPOSE)
            try {
                executeStreamingCollect(client, params).also { withContext(NonCancellable) { onComplete(it) } }
            } finally { client.close() }
        }
    }

    /** SC-06: isolated one-shot server search. Never attach chat, profile, photos or log. */
    internal suspend fun searchBarcode(sessionToken: String, route: Route, barcode: String,
        onComplete: suspend (ClaudeReply) -> Unit = {}): MyFood? = tagged(route) {
        withContext(Dispatchers.IO) {
            val request = CitedProductSearch.request(barcode)
            val requestId = newAiRequestId()
            val params = MessageCreateParams.builder()
                .putAdditionalHeader("Ahaarly-Request-Id", requestId.value)
                .putAdditionalHeader("Ahaarly-Purpose", "barcode_web_search")
                .model(route.model)
                .maxTokens(4096)
                .system(CitedProductSearch.instructions)
                .addUserMessage(request)
                .tools(listOf(mapper.readValue(CitedProductSearch.tool, BetaToolUnion::class.java)))
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(route.effort)).build())
                .integrityHeaders(requestId)
                .build()
            val client = connect(sessionToken, "barcode_web_search")
            try {
                val result = executeStreamingCollect(client, params)
                withContext(NonCancellable) { onComplete(result) }
                CitedProductSearch.parse(barcode, result.stopReason, result.blocks)
            } finally { client.close() }
        }
    }

    /** LT-12: the chat's one web search. Only the query goes; never the chat, photos or history. */
    internal suspend fun searchWeb(sessionToken: String, route: Route, query: String,
        onComplete: suspend (ClaudeReply) -> Unit = {}): String = tagged(route) {
        withContext(Dispatchers.IO) {
            val requestId = newAiRequestId()
            val params = MessageCreateParams.builder()
                .putAdditionalHeader("Ahaarly-Request-Id", requestId.value)
                .putAdditionalHeader("Ahaarly-Purpose", "chat_web_search")
                .model(route.model)
                .maxTokens(4096)
                .system(WebSearch.instructions)
                .addUserMessage(query)
                .tools(listOf(mapper.readValue(WebSearch.TOOL_JSON, BetaToolUnion::class.java)))
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(route.effort)).build())
                .integrityHeaders(requestId)
                .build()
            val client = connect(sessionToken, "chat_web_search")
            try {
                val result = executeStreamingCollect(client, params)
                withContext(NonCancellable) { onComplete(result) }
                WebSearch.result(result.stopReason, result.blocks)
            } finally { client.close() }
        }
    }

    /** Spec 14, MR-06: a short chat title on the fast tier, low effort, no tools. */
    suspend fun title(
        sessionToken: String, route: Route, transcript: String, onComplete: suspend (ClaudeReply) -> Unit = {},
    ): ClaudeReply = tagged(route) { titleCall(sessionToken, route, transcript, onComplete) }

    /** OB-06a: failed calls carry the route's tier so telemetry can report it. */
    private suspend fun <T> tagged(route: Route, call: suspend () -> T): T = try {
        if (!online()) throw AnthropicIoException("No network")
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw ClaudeCallException(route.tier, e)
    }

    private suspend fun titleCall(
        sessionToken: String, route: Route, transcript: String, onComplete: suspend (ClaudeReply) -> Unit,
    ): ClaudeReply = withContext(Dispatchers.IO) {
        val requestId = newAiRequestId()
        val params = MessageCreateParams.builder()
            .putAdditionalHeader("Ahaarly-Request-Id", requestId.value)
            .putAdditionalHeader("Ahaarly-Purpose", "title")
            .model(route.model)
            .maxTokens(1024)
            .system(ChatTitle.instructions)
            .addUserMessage(transcript)
            .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(route.effort)).build())
            .integrityHeaders(requestId)
            .build()
        val client = connect(sessionToken, "title")
        try {
            executeStreamingCollect(client, params).also {
                withContext(NonCancellable) { onComplete(it) }
            }
        } finally {
            client.close()
        }
    }

    /** X-1: stream non-interactive calls so long upstream work (e.g. web search) never hits header timeouts. */
    private suspend fun executeStreamingCollect(
        client: com.anthropic.client.AnthropicClient,
        params: MessageCreateParams,
    ): ClaudeReply = runInterruptible {
        client.beta().messages().withRawResponse().createStreaming(params)
    }.use { raw ->
        val accumulator = BetaMessageAccumulator.create()
        var finished = false
        raw.parse().use { stream ->
            val events = stream.stream().iterator()
            while (runInterruptible { events.hasNext() }) {
                kotlin.coroutines.coroutineContext.ensureActive()
                val event = runInterruptible { events.next() }
                accumulator.accumulate(event)
                if (event.messageStop().isPresent) {
                    finished = true
                    break
                }
            }
        }
        if (!finished) throw InterruptedReply()
        val reply = accumulator.message()
        val usage = reply.usage()
        ClaudeReply(
            stopReason = reply.stopReason().map { it.asString() }.orElse(null),
            blocks = Json.parseToJsonElement(mapper.writeValueAsString(reply)).jsonObject.getValue("content").jsonArray,
            model = reply.model().asString(),
            inputTokens = usage.inputTokens(),
            outputTokens = usage.outputTokens(),
            cacheWrite = usage.cacheCreationInputTokens().orElse(0),
            cacheRead = usage.cacheReadInputTokens().orElse(0),
            requestId = raw.headers().values("request-id").firstOrNull(),
        )
    }

    private suspend fun streamingReply(
        sessionToken: String, route: Route, messages: List<JsonObjectMessage>, onText: (String) -> Unit,
        system: JsonArray, tools: List<BetaToolUnion>, purpose: String, maxTokens: Long,
        onComplete: suspend (ClaudeReply) -> Unit,
    ): ClaudeReply =
        withContext(Dispatchers.IO) {
            val requestId = newAiRequestId()
            val params = MessageCreateParams.builder()
                .putAdditionalHeader("Ahaarly-Request-Id", requestId.value)
                .putAdditionalHeader("Ahaarly-Purpose", purpose)
                .model(route.model)
                .maxTokens(maxTokens)
                .tools(tools)
                .toolChoice(BetaToolChoiceAuto.builder().disableParallelToolUse(true).build())
                .systemOfBetaTextBlockParams(system.map {
                    mapper.readValue(it.toString(), BetaTextBlockParam::class.java)
                })
                // CL-08a: last guard, so a chat saved in a broken order cannot fail every request.
                .messages(paired(messages).map { mapper.readValue(it.json, BetaMessageParam::class.java) })
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .addBeta("server-side-fallback-2026-07-01")
                .fallbacks(BetaFallbacksParam.ofDefault())
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.of(route.effort)).build())
                .integrityHeaders(requestId)
                .build()
            val scope = coroutineContext[TurnClient]?.takeIf { it.owner === this@ClaudeService && it.credential == sessionToken }
            val client = scope?.client ?: connect(sessionToken, purpose).also { if (scope != null) scope.client = it }
            try {
                runInterruptible { client.beta().messages().withRawResponse().createStreaming(params) }.use { raw ->
                    val accumulator = BetaMessageAccumulator.create()
                    var finished = false
                    var shownText = false
                    raw.parse().use { stream ->
                        val events = stream.stream().iterator()
                        while (runInterruptible { events.hasNext() }) {
                            coroutineContext.ensureActive()
                            val event = runInterruptible { events.next() }
                            accumulator.accumulate(event)
                            event.contentBlockStart().orElse(null)?.contentBlock()?.text()?.orElse(null)?.let {
                                if (shownText) onText("\n\n")
                                shownText = true
                                if (it.text().isNotEmpty()) onText(it.text())
                            }
                            event.contentBlockDelta().orElse(null)?.delta()?.text()?.orElse(null)?.let {
                                onText(it.text())
                            }
                            if (event.messageStop().isPresent) {
                                finished = true
                                break
                            }
                        }
                    }
                    if (!finished) throw InterruptedReply()
                    val reply = accumulator.message()
                    val usage = reply.usage()
                    val reason = reply.stopReason().map { it.asString() }.orElse(null)
                    val blocks = if (reason == "end_turn" || reason == "tool_use") {
                        Json.parseToJsonElement(mapper.writeValueAsString(reply)).jsonObject.getValue("content").jsonArray
                    } else JsonArray(emptyList())
                    ClaudeReply(
                        stopReason = reason,
                        blocks = blocks,
                        model = reply.model().asString(),
                        inputTokens = usage.inputTokens(),
                        outputTokens = usage.outputTokens(),
                        cacheWrite = usage.cacheCreationInputTokens().orElse(0),
                        cacheRead = usage.cacheReadInputTokens().orElse(0),
                        requestId = raw.headers().values("request-id").firstOrNull(),
                    ).also { withContext(NonCancellable) { onComplete(it) } }
                }
            } finally {
                if (scope == null) closeStreamingClient(client)
            }
        }
}

@JvmInline
value class JsonObjectMessage(val json: String)

/** CL-08a: the request's messages with every tool call and result paired as the API requires. */
internal fun paired(messages: List<JsonObjectMessage>): List<JsonObjectMessage> {
    val parsed = messages.map { Json.parseToJsonElement(it.json).jsonObject }
    val repaired = com.piyushdoorwar.ahaarly.core.chat.ToolPairing.repair(parsed)
    return if (repaired == parsed) messages else repaired.map { JsonObjectMessage(it.toString()) }
}

internal class InterruptedReply : IllegalStateException()

/** OB-06a: a failed Claude call and the tier of the route it used. */
class ClaudeCallException(val tier: ModelTier, override val cause: Exception) : Exception(cause)

/** OB-06a: what telemetry may report about a failed Claude call; never the API's message. */
data class ClaudeFailure(val httpStatus: Int?, val reason: String, val tier: String)

fun claudeFailure(error: Throwable): ClaudeFailure {
    val tier = (error as? ClaudeCallException)?.tier?.name?.lowercase().orEmpty()
    return when (val cause = (error as? ClaudeCallException)?.cause ?: error) {
        is AnthropicServiceException -> ClaudeFailure(
            cause.statusCode(),
            ClaudeErrorReason.of(cause.statusCode(), cause.errorType().map { it.asString() }.orElse(null),
                cause.apiMessage().orElse(null)),
            tier,
        )
        is AnthropicIoException -> ClaudeFailure(null, ClaudeErrorReason.NETWORK, tier)
        is InterruptedReply -> ClaudeFailure(null, ClaudeErrorReason.INTERRUPTED, tier)
        else -> ClaudeFailure(null, ClaudeErrorReason.OTHER, tier)
    }
}

/** CL-26: the attempt ended because nothing arrived within the idle limit; its partial text is kept. */
fun stalledReply(error: Throwable): Boolean =
    generateSequence(error) { it.cause }.take(8).any { it is SocketTimeoutException }

/** CL-12/ST-04: SDK exception messages can include API bodies. Surface fixed messages only. */
fun claudeError(error: Exception, testing: Boolean = false): String = when (error) {
    is ClaudeCallException -> claudeError(error.cause, testing)
    is AnthropicServiceException -> {
        val type = error.errorType().map { it.asString() }.orElse(null)
        when {
            error.statusCode() == 401 -> if (testing) "Sign-in expired" else "Sign-in expired. Please sign in again."
            error.statusCode() == 403 -> "Access denied for this request."
            error.statusCode() == 429 || type == "rate_limit_error" -> "Rate limited, try again shortly"
            error.statusCode() in 500..599 || type in setOf("overloaded_error", "api_error") -> "Claude is busy. Try again."
            // CL-12: the API's own message describes what was wrong with the request. Shown, never logged.
            else -> "Claude rejected the request (${error.statusCode()}): " +
                error.apiMessage().orElse(type ?: "no details").take(200)
        }
    }
    is AnthropicIoException -> "No connection"
    is InterruptedReply -> "Reply was interrupted. Try again."
    else -> "Claude couldn't process the request (${error::class.java.simpleName.ifBlank { "unknown" }})."
}
