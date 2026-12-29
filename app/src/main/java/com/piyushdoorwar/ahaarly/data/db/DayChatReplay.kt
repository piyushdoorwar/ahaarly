package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.lookup.WebSearch
import com.piyushdoorwar.ahaarly.core.lookup.WebSearchCard
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.core.barcode.PhotoProductLookup
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.dashboard.DrinkTurn
import com.piyushdoorwar.ahaarly.core.chat.MealPlanning
import com.piyushdoorwar.ahaarly.core.chat.PhotoReplay
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.model.SavedFoodEvidence
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import java.io.File
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** APP-7: chat history replay, tool-result freezing, and message classification helpers for DayChatRepository. */
internal class DayChatReplay(
    private val db: AhaarlyDatabase,
    private val dao: DayDao,
    private val photos: PhotoStore,
    private val editTargetCurrent: suspend (FoodEntry) -> Boolean,
) {
    /** CL-08: the next sent user turn freezes the preceding proposal's result. */
    suspend fun resultsFor(previous: ChatMessage?, choice: List<String>? = null): List<JsonObject> =
        previous?.takeIf { it.role == "assistant" }?.let {
            val entries = dao.proposalEntries(it.id)
            val resolution = proposalResolution(it, entries)
            toolResults(it, entries, db.drinkDao().proposal(it.id), dao.actionsForMessage(it.id), choice, resolution)
        }.orEmpty()

    private fun toolResults(
        previous: ChatMessage, entries: List<FoodEntry>, drinks: List<DrinkEntry>, actions: List<ChatActionRow>,
        choice: List<String>?, resolution: String?,
    ): List<JsonObject> =
        Json.decodeFromString<JsonArray>(previous.api_content).map { it.jsonObject }
            .filter {
                it.isProposal() || it.isTool(RequestPlan.APP_ACTION_TOOL) || it.isTool(ChoiceQuestion.TOOL) ||
                    it.isTool(MealPlanning.PLAN_TOOL) || it.isTool(WebSearch.TOOL)
            }.map { tool ->
                // LT-16: a message sent while the card waits counts as Not now.
                if (tool.isTool(WebSearch.TOOL)) return@map buildJsonObject {
                    put("type", "tool_result")
                    put("tool_use_id", requireNotNull(tool.field("id")))
                    put("content", actions.firstOrNull { it.type == WebSearch.ACTION }
                        ?.let { runCatching { Json.decodeFromString<WebSearchCard>(it.payload).result }.getOrNull() }
                        ?: WebSearch.DECLINED)
                }
                // SK-44: a choice card is answered by the selection, or as typed when I wrote a reply instead.
                if (tool.isTool(ChoiceQuestion.TOOL)) return@map ChoiceQuestion.toolResult(requireNotNull(tool.field("id")), choice)
                if (tool.isTool(MealPlanning.PLAN_TOOL)) return@map mealPlanToolResult(
                    requireNotNull(tool.field("id")), actions.firstOrNull { it.type == MEAL_PLAN },
                )
                val isAction = tool.isTool(RequestPlan.APP_ACTION_TOOL)
                val outcome = if (isAction) actions.firstOrNull { it.id == previous.id }?.state ?: "unavailable"
                else proposalStatus(entries, drinks, resolution)
                val result = buildJsonObject {
                    put("status", outcome)
                    // SK-08: tell a user's discard apart from a call the app rejected.
                    if (outcome == "discarded") put("reason", if (isAction) "user_discarded" else resolution ?: "user_discarded")
                    val confirmed = entries.takeIf { !isAction && outcome == "confirmed" }.orEmpty()
                    if (!isAction && outcome == "confirmed") put("drinks", JsonArray(drinks.filter(DrinkEntry::isLoggedDrink).map {
                        buildJsonObject {
                            // SK-67: as SK-51 does for food, so a correction can name the drink.
                            put("drink_id", it.id)
                            put("name", it.label)
                            put("volume_ml", it.volumeMl)
                            put("food_date", it.date)
                        }
                    }))
                    put("items", JsonArray(confirmed.map { entry ->
                        val food = entry.foodItem()
                        buildJsonObject {
                            put("entry_id", entry.editOriginal()?.id ?: entry.id)
                            if (entry.status == EDIT_APPLIED) put("edited", true)
                            put("name", food.name)
                            put("quantity", food.quantity)
                            put("unit", food.unit)
                            put("meal_type", food.mealType.key)
                            put("eaten_at", food.eatenAt.atOffset(food.eatenAtOffset).toString())
                            put("food_date", entry.date)
                            entry.brand?.let { put("brand", it) }
                            entry.product_size?.let { put("product_size", it) }
                            entry.note?.let { put("note", it) }
                            food.allValues().forEach { (key, value) -> put(key, value) }
                        }
                    }))
                    // SK-51: the correction rule sits beside the entry IDs, where Claude decides.
                    if (confirmed.isNotEmpty()) put("edit_hint", RequestPlan.EDIT_HINT)
                }
                buildJsonObject {
                    put("type", "tool_result")
                    put("tool_use_id", requireNotNull(tool.field("id")))
                    put("content", result.toString())
                }
            }

    suspend fun proposalResolution(message: ChatMessage, entries: List<FoodEntry>): String? =
        message.proposal_resolution ?: PROPOSAL_TARGET_CHANGED.takeIf {
            entries.any { it.status == "proposed" && !editTargetCurrent(it) }
        }

    /** CL-08: report a later terminal state for a proposal whose pending result was already sent. */
    suspend fun resolvedProposalContext(history: List<ChatMessage>, immediate: String?): List<JsonObject> {
        val userBlocks = history.filter { it.role == "user" }.flatMap { Json.decodeFromString<JsonArray>(it.api_content) }
            .map { it.jsonObject }
        val pending = userBlocks.filter {
            it.field("type") == "tool_result" &&
                it.field("content")?.let { value ->
                    runCatching { Json.parseToJsonElement(value).jsonObject.field("status") }.getOrNull() == "pending"
                } == true
        }.mapNotNull { it.field("tool_use_id") }.toSet()
        if (pending.isEmpty()) return emptyList()
        val reported = userBlocks.mapNotNull { it.field("text")?.takeIf { text -> text.startsWith(PROPOSAL_CONTEXT) } }.toSet()
        return history.filter { it.role == "assistant" && it.id != immediate && RequestPlan.PROPOSAL_TOOL in it.api_content }
            .flatMap { message ->
                val calls = Json.decodeFromString<JsonArray>(message.api_content).map { it.jsonObject }
                    .filter { it.isProposal() && it.field("id") in pending }
                if (calls.isEmpty()) return@flatMap emptyList()
                val reason = proposalResolution(message, dao.proposalEntries(message.id)) ?: return@flatMap emptyList()
                calls.map { call ->
                    PROPOSAL_CONTEXT + buildJsonObject {
                        put("tool_use_id", requireNotNull(call.field("id")))
                        put("status", "discarded")
                        put("reason", reason)
                    }
                }.filterNot { it in reported }.map(RequestPlan::text)
            }
    }

    internal fun imageBlock(file: File): JsonObject = buildJsonObject {
        put("type", "image")
        put("source", buildJsonObject {
            put("type", "base64")
            put("media_type", "image/jpeg")
            put("data", Base64.getEncoder().encodeToString(file.readBytes()))
        })
    }

    /** CL-09a, CL-09c: image bytes go only with the latest turn; earlier photos replay a text marker. */
    fun replay(history: List<ChatMessage>, retention: Int): List<JsonObjectMessage> {
        val hasMissing = history.any { turn -> turn.apiImagePaths().any { !photos.file(it).isFile } }
        val replayBlocks = Lookups.redactHealthResultsForReplay(
            history.map { Json.decodeFromString<JsonArray>(it.api_content) },
        )
        return history.mapIndexedNotNull { index, turn ->
            val files = turn.apiImagePaths().map(photos::file)
            val blocks = replayBlocks[index]
            val content = when {
                hasMissing && index < history.lastIndex -> {
                    val description = buildList {
                        turn.text?.let(::add)
                        addAll(turn.photoProductContext())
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
                    val latest = index == history.lastIndex
                    val present = files.map(File::isFile)
                    val hydrated = PhotoReplay.images(latest, present) { imageBlock(files[it]) } +
                        PhotoReplay.note(latest, present)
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
}

/** LT-03: lookup results are stored as user turns with no text or photo; they are not mine. */
fun ChatMessage.isSentByMe(): Boolean = role == "user" && (text != null || image_paths != null) && !isLabelFallback()

fun ChatMessage.imagePaths(): List<String> = image_paths?.let { Json.decodeFromString<List<String>>(it) }.orEmpty()

internal fun JsonObject.field(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull

/** PK-05: keep photos visible in the local chat, but do not hydrate withheld photos on replay. */
internal fun ChatMessage.photoProductContext(): List<String> =
    if (role != "user" || image_paths == null || "App photo barcode: " !in api_content) emptyList()
    else Json.decodeFromString<JsonArray>(api_content).mapNotNull { block ->
        block.jsonObject.takeIf { it.field("type") == "text" }?.field("text")
            ?.takeIf { PhotoProductLookup.barcode(it) != null }
    }

internal fun ChatMessage.apiImagePaths(): List<String> {
    val withheld = DayLabelRouting.indices(this)
    if (withheld.isNotEmpty()) return imagePaths().filterIndexed { index, _ -> index !in withheld }
    return if (photoProductContext().any { PhotoProductLookup.withholdsPhotos(it) } ||
        role == "user" && LOCAL_LABEL_PHOTO_MARKER in api_content &&
        Json.decodeFromString<JsonArray>(api_content).any { it == RequestPlan.text(LOCAL_LABEL_PHOTO_MARKER) })
        emptyList() else imagePaths()
}

internal fun List<ChatMessage>.savedFoodEvidence(): List<SavedFoodEvidence> = filter(ChatMessage::isSentByMe).map { message ->
    val selected = if ("selected" !in message.api_content) emptyList() else {
        Json.decodeFromString<JsonArray>(message.api_content).flatMap { block ->
            block.jsonObject.field("content")?.let(ChoiceQuestion::selected).orEmpty()
        }
    }
    val scanned = message.photoProductContext().mapNotNull { PhotoProductLookup.savedRef(it) }
    SavedFoodEvidence(message.text.orEmpty(), (selected + scanned).distinct())
}

internal fun JsonObject.isTool(name: String): Boolean = field("type") == "tool_use" && field("name") == name
internal fun JsonObject.isProposal(): Boolean = isTool(RequestPlan.PROPOSAL_TOOL)
private const val PROPOSAL_CONTEXT = "App proposal status: "

/** Keep the original answer to any tool still awaiting its result (in particular a tapped choice). */
internal fun ChatMessage.withToolResults(results: List<JsonObject>): ChatMessage =
    copy(api_content = RequestPlan.withToolResults(Json.decodeFromString(api_content), results).toString())

internal const val STOPPED_REPLY = "stopped_reply"
internal fun ChatActionRow.stoppedText(): String? = if (type == STOPPED_REPLY)
    runCatching { Json.decodeFromString<String>(payload) }.getOrNull() else null

/** QE-05/RP-01: local origins remain distinguishable after a backup/restore. */
internal const val QUICK_REPLY = "Read without AI"
internal const val LOCAL_LABEL_REPLY = "Read from label"
internal const val LOCAL_LABEL_PHOTO_MARKER = "App local label review: OCR processed on device; original photo not sent."
internal fun ChatMessage.isQuickReply(): Boolean = role == "assistant" && text in setOf(QUICK_REPLY, LOCAL_LABEL_REPLY) && api_content.contains("toolu_local_")
internal fun ChatMessage.isLocalBarcodeReply(): Boolean = role == "assistant" &&
    text?.startsWith("Scanned ") == true && text.endsWith(". Review this item before saving.") && api_content.contains("toolu_local_")
/** MP-73: the local reply to a food chosen from My Foods, entered by hand or added from the meal plan. */
internal fun ChatMessage.isLocalChosenFoodReply(): Boolean = role == "assistant" &&
    text in com.piyushdoorwar.ahaarly.core.chat.ChosenFood.proposalReplies && api_content.contains("toolu_local_")
/** MP-73, LK-10: the quiet done-line a local logging reply draws as, old stored sentences included. */
internal fun ChatMessage.localDoneLine(): String? =
    if (isLocalChosenFoodReply() || role == "assistant" && text == LOCAL_LABEL_REPLY && api_content.contains("toolu_local_"))
        com.piyushdoorwar.ahaarly.core.chat.ChosenFood.doneLine(text) else null
/** A local turn that carries a proposal card: a scanned barcode or a chosen food (BC-09, MP-73). */
internal fun ChatMessage.isLocalProposalReply(): Boolean = isLocalBarcodeReply() || isLocalChosenFoodReply()
internal fun ChatMessage.isLocalHelp(): Boolean = role == "assistant" && api_content == "[]"
/** DH-46: the wordless local reply to a drink saved in the Add drink sheet. */
internal fun ChatMessage.isDrinkTurnReply(): Boolean =
    role == "assistant" && text == null && DrinkTurn.TOOL_ID_PREFIX in api_content
/** RP-01: quick entries, Log again copies (FU-04) and local help were not written by AI. */
internal fun ChatMessage.isReportableAiReply(): Boolean = role == "assistant" && !isQuickReply() &&
    !isLocalProposalReply() && !isLocalHelp() && !isCopiedReply() && !isDrinkTurnReply()
