package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.claude.ClaudeReply
import com.piyushdoorwar.ahaarly.core.chat.Route
import java.time.LocalDate

/** UL-01: persist the usage for each completed request, including intermediate replies. */
internal fun DayDao.recordUsage(purpose: String, route: Route, day: LocalDate? = null): suspend (ClaudeReply) -> Unit = { reply ->
    insertUsage(UsageRow(
        created_at = System.currentTimeMillis(),
        purpose = purpose,
        date = day?.toString(),
        model = reply.model,
        input_tokens = reply.inputTokens,
        output_tokens = reply.outputTokens,
        cache_creation_tokens = reply.cacheWrite,
        cache_read_tokens = reply.cacheRead,
        stop_reason = reply.stopReason,
        request_id = reply.requestId,
        route = route.reason.key,
        prompt_version = reply.promptVersion,
    ))
}
