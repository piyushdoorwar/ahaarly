package com.piyushdoorwar.ahaarly.data.db

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.claude.ClaudeReply
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.core.chat.ChatTitle
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.Route
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.chat.RequestedAction
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFoodMatcher
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.core.proposal.DrinkProposal
import com.piyushdoorwar.ahaarly.core.proposal.EstimatedFood
import com.piyushdoorwar.ahaarly.core.proposal.ProposalParser
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.data.telemetry.AppTelemetry
import java.io.File
import java.time.Instant
import java.time.LocalTime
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
    health: HealthConnectGateway,
    private val telemetry: AppTelemetry? = null,
) {
    private val dao = db.dayDao()
    private val foods = MyFoodRepository(db)
    private val actions = ChatActions(dao)
    private val lookups = ChatLookups(dao, health)

    suspend fun startTurn(chat: String, daily: LocalDate?, text: String, staged: List<File>, now: ZonedDateTime) {
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val paths = photos.retain(day, staged)
        try {
            db.withTransaction {
                val previous = dao.messages(chat).lastOrNull()
                val at = now.toInstant().toEpochMilli()
                dao.insertConversation(Conversation(chat, daily?.toString(), at, at, "New chat"))
                dao.touchConversation(chat, at)
                check(previous?.awaiting_reply != true)
                val results = previous?.takeIf { it.role == "assistant" }?.let {
                    toolResults(it, dao.proposalEntries(it.id), db.drinkDao().proposal(it.id), dao.actionsForMessage(it.id))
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
                        chat_id = chat,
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
        chat: String,
        key: String,
        settings: Settings,
        now: ZonedDateTime,
        onText: (String) -> Unit,
        onStatus: (String) -> Unit = {},
    ): String? {
        val history = dao.messages(chat)
        val waiting = history.lastOrNull()?.takeIf { it.awaiting_reply } ?: return null
        val day = LocalDate.parse(waiting.date)
        val sentAt = Instant.ofEpochMilli(waiting.created_at).atZone(now.zone)
        // Hidden lookup results (LT-03) are not exchanges; count only the messages I sent.
        val first = history.indices.reversed().asSequence().filter { history[it].isSentByMe() }
            .drop(12).firstOrNull() ?: 0
        val plan = withContext(Dispatchers.IO) { replay(history.subList(first, history.size), settings.photoDays) }
        val library = foods.snapshot()
        // LT-05, LT-06: a cached list while the library is small; past that, Claude searches.
        val savedContext = if (library.size <= MyFoodMatcher.LIMIT) {
            library.sortedBy(FoodReference::id).joinToString("\n", transform = MyFoodMatcher::contextLine)
        } else "${library.size} saved foods, not listed here. Call search_my_foods to find one."
        val system = RequestPlan.system(profile = settings.aboutMe.promptText(), myFoods = savedContext, stableFoods = true)
        // MR-03: photos in the new turn go to the deep tier; everything else to fast.
        val route = ModelRouting.chat(settings.models, newPhotos = waiting.imagePaths().isNotEmpty())
        // LT-02: run read-only lookups in the same turn, up to the per-message limit.
        val extra = mutableListOf<JsonObjectMessage>()
        val hidden = mutableListOf<ChatMessage>()
        val usages = mutableListOf<UsageRow>()
        var used = 0
        var reply: ClaudeReply
        while (true) {
            reply = claude.reply(key, route, plan + extra, onText, system)
            usages += reply.usage(day, System.currentTimeMillis(), route)
            val lookup = reply.blocks.map { it.jsonObject }.takeIf { reply.stopReason == "tool_use" }
                ?.firstOrNull { it.field("type") == "tool_use" && it.field("name") in Lookups.names } ?: break
            if (used > Lookups.MAX_PER_MESSAGE) {
                usages.forEach { dao.insertUsage(it) }
                return "Claude kept looking things up. Try again."
            }
            val name = requireNotNull(lookup.field("name"))
            val result = if (used == Lookups.MAX_PER_MESSAGE) Lookups.limitReached else {
                telemetry?.recordFeature("lookup_tool_used", "day_chat", detail = name)
                onStatus(lookups.status(name))
                lookups.run(name, lookup["input"]?.jsonObject ?: JsonObject(emptyMap()), library, settings,
                    DayBoundary.dayOf(now.toInstant(), now.zone), now.zone)
            }
            used++
            val results = JsonArray(listOf(buildJsonObject {
                put("type", "tool_result")
                put("tool_use_id", requireNotNull(lookup.field("id")))
                put("content", result)
            }))
            extra += JsonObjectMessage(buildJsonObject { put("role", "assistant"); put("content", reply.blocks) }.toString())
            extra += JsonObjectMessage(buildJsonObject { put("role", "user"); put("content", results) }.toString())
            val said = reply.blocks.map { it.jsonObject }.filter { it.field("type") == "text" }.mapNotNull { it.field("text") }
                .joinToString("\n\n").ifBlank { null }
            hidden += ChatMessage(id = UUID.randomUUID().toString(), date = day.toString(), role = "assistant", text = said,
                api_content = reply.blocks.toString(), created_at = System.currentTimeMillis(), chat_id = chat)
            hidden += ChatMessage(id = UUID.randomUUID().toString(), date = day.toString(), role = "user", text = null,
                api_content = results.toString(), created_at = System.currentTimeMillis(), chat_id = chat)
        }
        when (reply.stopReason) {
            "refusal" -> {
                db.withTransaction {
                    usages.forEach { dao.insertUsage(it) }
                    dao.update(waiting.copy(awaiting_reply = false))
                }
                return "Claude couldn't help with that message"
            }
            "max_tokens", "model_context_window_exceeded" -> {
                usages.forEach { dao.insertUsage(it) }
                return "Reply was cut off"
            }
            "end_turn", "tool_use" -> Unit
            else -> {
                usages.forEach { dao.insertUsage(it) }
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
            usages.forEach { dao.insertUsage(it) }
            return "Couldn't read Claude's estimate"
        }
        val requested = try {
            blocks.singleOrNull { it.isTool(RequestPlan.APP_ACTION_TOOL) }?.let {
                Json.decodeFromString<RequestedAction>(requireNotNull(it["input"]).toString())
            }
        } catch (_: IllegalArgumentException) {
            usages.forEach { dao.insertUsage(it) }
            return "Couldn't read the requested action"
        }
        val action = requested?.let { actions.resolve(it, history, assistantId, day) }
        val recent = history.asReversed().filter { it.role == "user" }.take(3)
        val recentText = recent.joinToString(" ") { it.text.orEmpty() }
        val hasRecentPhoto = recent.any { turn -> turn.imagePaths().any { photos.file(it).isFile } }
        val resolved = items.map { item ->
            val variants = if (hasRecentPhoto) emptyList() else MyFoodMatcher.resolve(library, item.myFoodId)?.let {
                MyFoodMatcher.unresolvedVariants(it, library, recentText)
            }.orEmpty()
            if (variants.isEmpty()) item.toEntry(assistantId, day, sentAt, library)
            else null to "Which saved ${item.name} did you have? ${variants.joinToString(" or ")}"
        }
        val entries = resolved.mapNotNull { it.first }
        val linkedFoods = mutableSetOf<String>()
        val warnings = resolved.mapNotNull { it.second }.toMutableList()
        val drinks = try {
            blocks.filter { it.isProposal() }.flatMap { tool ->
                ProposalParser.drinks(requireNotNull(tool["input"]).toString())
            }.mapNotNull { drink ->
                val (entry, warning) = resolveDrink(drink, assistantId, day, sentAt, settings.dashboard.bottleMl,
                    resolved.map { it.first })
                if (warning != null) warnings += warning
                if (entry?.foodEntryId != null && !linkedFoods.add(entry.foodEntryId)) {
                    warnings += "Review the total amount for ${entry.label} in one drink entry."
                    null
                } else entry
            }
        } catch (_: IllegalArgumentException) {
            usages.forEach { dao.insertUsage(it) }
            return "Couldn't read Claude's drink proposal"
        }
        val replyText = if (action == null) blocks.filter { it.field("type") == "text" }.mapNotNull { it.field("text") } else emptyList()
        val visibleText = (replyText + warnings)
            .joinToString("\n\n").ifBlank { null }
        db.withTransaction {
            usages.forEach { dao.insertUsage(it) }
            dao.update(waiting.copy(awaiting_reply = false))
            hidden.forEach { dao.insert(it) }
            dao.insert(
                ChatMessage(
                    id = assistantId,
                    date = day.toString(),
                    role = "assistant",
                    text = visibleText,
                    api_content = reply.blocks.toString(),
                    created_at = System.currentTimeMillis(),
                    chat_id = chat,
                ),
            )
            if (entries.isNotEmpty()) dao.insertEntries(entries)
            if (drinks.isNotEmpty()) db.drinkDao().restore(drinks)
            if (action != null) dao.insertAction(action)
            val title = entries.firstOrNull()?.name ?: drinks.firstOrNull()?.label ?: history.firstNotNullOfOrNull {
                it.text?.trim()?.lineSequence()?.firstOrNull()?.take(56)?.takeIf(String::isNotBlank)
            }
            if (title != null) dao.titleConversation(chat, title)
            dao.touchConversation(chat, System.currentTimeMillis())
        }
        return null
    }

    private suspend fun resolveDrink(
        drink: DrinkProposal, message: String, day: LocalDate, sentAt: ZonedDateTime,
        bottleMl: Double?, foodItems: List<FoodEntry?>,
    ): Pair<DrinkEntry?, String?> {
        val name = drink.name.trim().take(80).ifBlank { "Drink" }
        val volume = drink.volume(bottleMl) ?: return null to if (drink.my_bottle_fraction != null && bottleMl == null) {
            "How much does your bottle hold? You can also set its capacity from Dashboard > Add drink."
        } else "How much ${name.lowercase()} did you drink?"
        val food = drink.food_item_index?.let { foodItems.getOrNull(it) }
            ?: drink.existing_food_id?.let { dao.entry(it)?.takeIf(FoodEntry::isLogged) }
        if ((drink.food_item_index != null || drink.existing_food_id != null) && food == null) {
            return null to "Which food log entry should this drink be linked to?"
        }
        if (food != null && db.drinkDao().linked(food.id) != null) {
            return null to "${food.name} already has a drink in the hydration log. You can edit it in Dashboard."
        }
        val date = food?.date?.let(LocalDate::parse) ?: if (drink.food_date == null) day
            else runCatching { LocalDate.parse(drink.food_date) }.getOrNull()
                ?: return null to "Which day did you drink $name?"
        val statedTime = drink.consumed_at_local?.let {
            runCatching { LocalTime.parse(it) }.getOrNull() ?: return null to "When did you drink $name?"
        }
        val time = if (food != null) food.foodItem().let { it.eatenAt.atOffset(it.eatenAtOffset) }
            else EntryTime.resolve(date, statedTime, MealType.UNKNOWN, sentAt.toInstant(), sentAt.zone).toOffsetDateTime()
        if (time.toInstant().isAfter(sentAt.toInstant())) return null to "When did you drink $name?"
        return DrinkEntry(UUID.randomUUID().toString(), date.toString(), time.toInstant().toEpochMilli(),
            time.offset.totalSeconds, name, drink.plain_water, volume, food?.id, message, DRINK_PROPOSED) to null
    }

    /** Spec 14: Claude titles a chat after its first and third completed replies. */
    suspend fun autoTitleIfDue(chat: String, key: String, settings: Settings) {
        val sent = dao.messages(chat).count(ChatMessage::isSentByMe)
        if (sent != 1 && sent != 3) return
        if (dao.conversation(chat)?.renamed != false) return
        suggestTitle(chat, key, settings)?.let { dao.autoTitle(chat, it) }
    }

    /** Spec 14: a title from the visible text of the chat; null when Claude gives nothing usable. */
    suspend fun suggestTitle(chat: String, key: String, settings: Settings): String? {
        val messages = dao.messages(chat).mapNotNull { message -> message.text?.let { (message.role == "user") to it } }
        if (messages.isEmpty()) return null
        val route = ModelRouting.title(settings.models)
        val reply = claude.title(key, route, ChatTitle.transcript(messages))
        dao.insertUsage(UsageRow(created_at = System.currentTimeMillis(), purpose = "title", date = null,
            model = reply.model, input_tokens = reply.inputTokens, output_tokens = reply.outputTokens,
            cache_creation_tokens = reply.cacheWrite, cache_read_tokens = reply.cacheRead,
            stop_reason = reply.stopReason, request_id = reply.requestId, route = route.reason.key))
        val text = reply.blocks.map { it.jsonObject }.filter { it["type"]?.jsonPrimitive?.content == "text" }
            .joinToString(" ") { it["text"]?.jsonPrimitive?.content.orEmpty() }
        return ChatTitle.clean(text)
    }

    /** CL-08: the next sent user turn freezes the preceding proposal's result. */
    private fun toolResults(previous: ChatMessage, entries: List<FoodEntry>, drinks: List<DrinkEntry>, actions: List<ChatActionRow>): List<JsonObject> =
        Json.decodeFromString<JsonArray>(previous.api_content).map { it.jsonObject }
            .filter { it.isProposal() || it.isTool(RequestPlan.APP_ACTION_TOOL) }.map { tool ->
            val isAction = tool.isTool(RequestPlan.APP_ACTION_TOOL)
            val outcome = when {
                isAction -> actions.firstOrNull { it.id == previous.id }?.state ?: "unavailable"
                entries.isEmpty() && drinks.none { it.status != DRINK_DELETING } -> "discarded"
                entries.any { it.status == "proposed" } || drinks.any { it.status == DRINK_PROPOSED } -> "pending"
                else -> "confirmed"
            }
            val result = buildJsonObject {
                put("status", outcome)
                val confirmed = entries.takeIf { !isAction && outcome == "confirmed" }.orEmpty()
                if (!isAction && outcome == "confirmed") put("drinks", JsonArray(drinks.filter(DrinkEntry::isLoggedDrink).map {
                    buildJsonObject {
                        put("name", it.label)
                        put("volume_ml", it.volumeMl)
                        put("food_date", it.date)
                    }
                }))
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

    private fun EstimatedFood.toEntry(
        messageId: String, fallback: LocalDate, now: ZonedDateTime, library: List<FoodReference>,
    ): Pair<FoodEntry?, String?> {
        val day = foodDate ?: fallback
        if (day > fallback) return null to "I can log $name once its food date is today or earlier. What day did you eat it?"
        val ref = MyFoodMatcher.resolve(library, myFoodId)
        val saved = ref?.food
        val values = saved?.scale(quantity, unit)
        if (myFoodId != null && values == null) {
            return null to "I couldn't convert the amount for $name. What quantity did you have in its saved serving unit?"
        }
        val eatenAt = EntryTime.resolve(day, time, meal, now.toInstant(), now.zone)
        return FoodEntry(
            id = UUID.randomUUID().toString(), date = day.toString(),
            eaten_at = eatenAt.toInstant().toEpochMilli(), eaten_at_offset = eatenAt.offset.totalSeconds,
            meal_type = meal.key, name = saved?.name ?: name, brand = saved?.brand ?: brand, quantity = quantity, unit = unit,
            kcal = values?.get("kcal") ?: requireNotNull(kcal), protein_g = values?.get("protein_g") ?: requireNotNull(protein),
            carbs_g = values?.get("carbs_g") ?: requireNotNull(carbs), fat_g = values?.get("fat_g") ?: requireNotNull(fat),
            fiber_g = if (values != null) values["fiber_g"] else fibre,
            nutrients = Json.encodeToString(values?.filterKeys { com.piyushdoorwar.ahaarly.core.model.NutrientCatalog[it]?.core == false } ?: extras),
            confidence = if (saved != null) "high" else confidence, note = note,
            source = if (saved != null) "my_food" else "claude", my_food_id = ref?.id,
            proposal_message_id = messageId, created_at = now.toInstant().toEpochMilli(),
            updated_at = now.toInstant().toEpochMilli(), product_size = saved?.size ?: size,
        ) to null
    }
}

/** LT-03: lookup results are stored as user turns with no text or photo; they are not mine. */
fun ChatMessage.isSentByMe(): Boolean = role == "user" && (text != null || image_paths != null)

fun ChatMessage.imagePaths(): List<String> = image_paths?.let { Json.decodeFromString<List<String>>(it) }.orEmpty()

private fun JsonObject.field(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
internal fun JsonObject.isTool(name: String): Boolean = field("type") == "tool_use" && field("name") == name
private fun JsonObject.isProposal(): Boolean = isTool(RequestPlan.PROPOSAL_TOOL)

private fun ClaudeReply.usage(day: LocalDate, at: Long, route: Route) = UsageRow(
    route = route.reason.key,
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
