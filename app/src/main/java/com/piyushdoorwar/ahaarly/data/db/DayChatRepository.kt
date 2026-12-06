package com.piyushdoorwar.ahaarly.data.db

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.claude.ClaudeReply
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.proposal.EstimatedFood
import com.piyushdoorwar.ahaarly.core.proposal.ProposalParser
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class DayChatRepository(
    private val db: AhaarlyDatabase,
    private val photos: PhotoStore,
    private val claude: ClaudeService,
) {
    private val dao = db.dayDao()

    suspend fun startTurn(day: LocalDate, text: String, staged: List<File>, now: ZonedDateTime) {
        val paths = photos.retain(day, staged)
        try {
            db.withTransaction {
                val previous = dao.messages(day.toString()).lastOrNull()
                check(previous?.awaiting_reply != true)
                val results = previous?.takeIf { it.role == "assistant" }?.let {
                    toolResults(it, dao.entries(day.toString()).filter { entry -> entry.proposal_message_id == it.id })
                }.orEmpty()
                val blocks = JsonArray(results + RequestPlan.userText(day, now, text))
                dao.insert(
                    ChatMessage(
                        id = UUID.randomUUID().toString(),
                        date = day.toString(),
                        role = "user",
                        text = text.takeIf(String::isNotBlank),
                        image_paths = Json.encodeToString(paths).takeIf { paths.isNotEmpty() },
                        api_content = blocks.toString(),
                        created_at = now.toInstant().toEpochMilli(),
                        awaiting_reply = true,
                    ),
                )
            }
        } catch (e: Exception) {
            paths.forEach { photos.file(it).delete() }
            throw e
        }
        staged.forEach(File::delete)
    }

    suspend fun complete(
        day: LocalDate,
        key: String,
        settings: Settings,
        now: ZonedDateTime,
        onText: (String) -> Unit,
    ): String? {
        val history = dao.messages(day.toString())
        val waiting = history.lastOrNull()?.takeIf { it.awaiting_reply } ?: return null
        val first = history.indices.reversed().asSequence().filter { history[it].role == "user" }
            .drop(12).firstOrNull() ?: 0
        val plan = withContext(Dispatchers.IO) { replay(history.subList(first, history.size), settings.photoDays) }
        val reply = claude.reply(key, settings, plan, onText)
        val usage = reply.usage(day, now.toInstant().toEpochMilli())
        when (reply.stopReason) {
            "refusal" -> {
                db.withTransaction {
                    dao.insertUsage(usage)
                    dao.update(waiting.copy(awaiting_reply = false))
                }
                return "Claude couldn't help with that message"
            }
            "max_tokens", "model_context_window_exceeded" -> {
                dao.insertUsage(usage)
                return "Reply was cut off"
            }
            "end_turn", "tool_use" -> Unit
            else -> {
                dao.insertUsage(usage)
                return "Claude did not finish the reply"
            }
        }
        val blocks = reply.blocks.map { it.jsonObject }
        val assistantId = UUID.randomUUID().toString()
        val items = try {
            blocks.filter { it.isProposal() }.flatMap {
                ProposalParser.parse(requireNotNull(it["input"]).toString())
            }
        } catch (_: IllegalArgumentException) {
            dao.insertUsage(usage)
            return "Couldn't read Claude's estimate"
        }
        val visibleText = blocks.filter { it.field("type") == "text" }
            .mapNotNull { it.field("text") }.joinToString("\n\n").ifBlank { null }
        db.withTransaction {
            dao.insertUsage(usage)
            dao.update(waiting.copy(awaiting_reply = false))
            dao.insert(
                ChatMessage(
                    id = assistantId,
                    date = day.toString(),
                    role = "assistant",
                    text = visibleText,
                    api_content = reply.blocks.toString(),
                    created_at = System.currentTimeMillis(),
                ),
            )
            val sentAt = Instant.ofEpochMilli(waiting.created_at).atZone(now.zone)
            if (items.isNotEmpty()) dao.insertEntries(items.map { it.toEntry(assistantId, day, sentAt) })
        }
        return null
    }

    /** CL-08: the next sent user turn freezes the preceding proposal's result. */
    private fun toolResults(previous: ChatMessage, entries: List<FoodEntry>): List<JsonObject> =
        Json.decodeFromString<JsonArray>(previous.api_content).map { it.jsonObject }.filter { it.isProposal() }.map { tool ->
            val outcome = when {
                entries.isEmpty() -> "discarded"
                entries.any { it.status == "proposed" } -> "pending"
                else -> "confirmed"
            }
            val result = buildJsonObject {
                put("status", outcome)
                val confirmed = entries.takeIf { outcome == "confirmed" }.orEmpty()
                put("items", JsonArray(confirmed.map { entry ->
                    val food = entry.foodItem()
                    buildJsonObject {
                        put("name", food.name)
                        put("quantity", food.quantity)
                        put("unit", food.unit)
                        put("meal_type", food.mealType.key)
                        put("eaten_at", food.eatenAt.atOffset(food.eatenAtOffset).toString())
                        food.allValues().forEach { (key, value) -> put(key, value) }
                    }
                }))
            }
            buildJsonObject {
                put("type", "tool_result")
                put("tool_use_id", requireNotNull(tool.field("id")))
                put("content", result.toString())
            }
        }

    /** CL-09a: if a photo is gone, earlier messages replay as text. The active turn is intact. */
    private fun replay(history: List<ChatMessage>, retention: Int): List<JsonObjectMessage> {
        val hasMissing = history.any { turn -> turn.imagePaths().any { !photos.file(it).isFile } }
        return history.mapIndexedNotNull { index, turn ->
            val files = turn.imagePaths().map(photos::file)
            val blocks = Json.decodeFromString<JsonArray>(turn.api_content)
            val content = when {
                hasMissing && index < history.lastIndex -> {
                    val description = buildList {
                        turn.text?.let(::add)
                        if (files.any { it.isFile }) add("[photo attached in earlier turn]")
                        val gone = files.count { !it.isFile }
                        repeat(gone) {
                            add(if (retention > 0) "[photo removed after $retention days]" else "[photo removed]")
                        }
                    }.joinToString("\n")
                    if (description.isBlank()) return@mapIndexedNotNull null
                    JsonArray(listOf(RequestPlan.text(description)))
                }
                turn.role == "user" -> {
                    val hydrated = files.map { file ->
                        if (!file.isFile) return@map RequestPlan.text("[photo removed]")
                        buildJsonObject {
                            put("type", "image")
                            put("source", buildJsonObject {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", Base64.getEncoder().encodeToString(file.readBytes()))
                            })
                        }
                    }
                    // The first retained user turn cannot reference a tool from a dropped exchange.
                    val safeBlocks = if (hasMissing || index == 0) {
                        blocks.filter { it.jsonObject.field("type") != "tool_result" }
                    } else blocks
                    JsonArray(safeBlocks + hydrated)
                }
                else -> blocks
            }
            JsonObjectMessage(buildJsonObject {
                put("role", turn.role)
                put("content", content)
            }.toString())
        }
    }

    private fun EstimatedFood.toEntry(messageId: String, day: LocalDate, now: ZonedDateTime): FoodEntry {
        val eatenAt = EntryTime.resolve(day, time, meal, now.toInstant(), now.zone)
        return FoodEntry(
            id = UUID.randomUUID().toString(), date = day.toString(),
            eaten_at = eatenAt.toInstant().toEpochMilli(), eaten_at_offset = eatenAt.offset.totalSeconds,
            meal_type = meal.key, name = name, brand = null, quantity = quantity, unit = unit,
            kcal = kcal, protein_g = protein, carbs_g = carbs, fat_g = fat, fiber_g = fibre,
            nutrients = Json.encodeToString(extras), confidence = confidence, note = note,
            proposal_message_id = messageId, created_at = now.toInstant().toEpochMilli(),
            updated_at = now.toInstant().toEpochMilli(),
        )
    }
}

fun ChatMessage.imagePaths(): List<String> = image_paths?.let { Json.decodeFromString<List<String>>(it) }.orEmpty()

private fun JsonObject.field(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
private fun JsonObject.isProposal(): Boolean =
    field("type") == "tool_use" && field("name") == RequestPlan.PROPOSAL_TOOL

private fun ClaudeReply.usage(day: LocalDate, at: Long) = UsageRow(
    created_at = at,
    purpose = "chat",
    date = day.toString(),
    model = model,
    input_tokens = inputTokens,
    output_tokens = outputTokens,
    cache_creation_tokens = cacheWrite,
    cache_read_tokens = cacheRead,
    stop_reason = stopReason,
    request_id = requestId,
)
