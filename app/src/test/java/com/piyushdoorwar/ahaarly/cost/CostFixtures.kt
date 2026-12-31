package com.piyushdoorwar.ahaarly.cost

import kotlinx.serialization.json.*

/** Invented provider streams: for capturing the app's request and for the fixture tests. */
object CostFixtures {
    fun usage(input: Long = 1000, write: Long = 0, read: Long = 0, output: Long = 100, searches: Long = 0) =
        TokenCounts(input = input, cacheWrite5m = write, cacheRead = read, output = output, searches = searches)

    fun textReply(model: String, text: String = "Invented reply.", tokens: TokenCounts = usage(),
        stop: String = "end_turn") = stream(model, tokens, stop,
        buildJsonObject { put("type", "text"); put("text", "") },
        buildJsonObject { put("type", "text_delta"); put("text", text) })

    fun toolReply(model: String, name: String, input: String, tokens: TokenCounts = usage()) = stream(model, tokens,
        "tool_use",
        buildJsonObject { put("type", "tool_use"); put("id", "toolu_invented_1"); put("name", name); putJsonObject("input") {} },
        buildJsonObject { put("type", "input_json_delta"); put("partial_json", input) })

    private fun stream(model: String, tokens: TokenCounts, stop: String, block: JsonObject, delta: JsonObject): String {
        fun event(type: String, body: JsonObjectBuilder.() -> Unit) =
            "event: $type\ndata: ${buildJsonObject { put("type", type); body() }}\n\n"
        return event("message_start") {
            putJsonObject("message") {
                put("id", "msg_invented"); put("type", "message"); put("role", "assistant"); put("model", model)
                putJsonArray("content") {}
                put("stop_reason", JsonNull); put("stop_sequence", JsonNull)
                putJsonObject("usage") {
                    put("input_tokens", tokens.input); put("output_tokens", 1)
                    put("cache_creation_input_tokens", tokens.cacheWrite5m); put("cache_read_input_tokens", tokens.cacheRead)
                }
            }
        } + event("content_block_start") { put("index", 0); put("content_block", block) } +
            event("content_block_delta") { put("index", 0); put("delta", delta) } +
            event("content_block_stop") { put("index", 0) } +
            event("message_delta") {
                putJsonObject("delta") { put("stop_reason", stop); put("stop_sequence", JsonNull) }
                putJsonObject("usage") {
                    put("output_tokens", tokens.output)
                    if (tokens.searches > 0) putJsonObject("server_tool_use") { put("web_search_requests", tokens.searches) }
                }
            } + event("message_stop") {}
    }
}
