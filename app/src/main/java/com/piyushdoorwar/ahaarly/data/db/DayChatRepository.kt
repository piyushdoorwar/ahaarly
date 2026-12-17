package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.barcode.PhotoProductLookup
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.model.MyFood
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.claude.ClaudeReply
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.core.chat.ChatTitle
import com.piyushdoorwar.ahaarly.core.chat.MealPlanning
import com.piyushdoorwar.ahaarly.core.chat.WeekDigest
import com.piyushdoorwar.ahaarly.core.chat.QuickEntry
import com.piyushdoorwar.ahaarly.core.chat.QuickItem
import com.piyushdoorwar.ahaarly.core.chat.QuickRead
import com.piyushdoorwar.ahaarly.core.chat.LocalLabelEntry
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import kotlinx.coroutines.CancellationException
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ModelTier
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.chat.RouteReason
import com.piyushdoorwar.ahaarly.core.chat.SkillLimits
import com.piyushdoorwar.ahaarly.core.chat.SkillIssue
import com.piyushdoorwar.ahaarly.core.chat.SkillValidation
import com.piyushdoorwar.ahaarly.core.chat.DrinkLink
import com.piyushdoorwar.ahaarly.core.chat.validateDrink
import com.piyushdoorwar.ahaarly.core.chat.validateTerminalCalls
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.chat.RequestedAction
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.chat.requireValid
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFoodMatcher
import com.piyushdoorwar.ahaarly.core.model.SavedFoodEvidence
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.model.rememberedSavedFoodContext
import com.piyushdoorwar.ahaarly.core.model.savedFoodSelectionProblem
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.core.proposal.DrinkProposal
import com.piyushdoorwar.ahaarly.core.proposal.EstimatedFood
import com.piyushdoorwar.ahaarly.core.proposal.ProposalParser
import com.piyushdoorwar.ahaarly.core.proposal.activeLabelProblems
import com.piyushdoorwar.ahaarly.core.proposal.labelProblems
import com.piyushdoorwar.ahaarly.core.proposal.labelAssociationIssue
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.data.telemetry.AppTelemetry
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.piyushdoorwar.ahaarly.core.chat.FinishedStep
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
    private val lookupCatalogProduct: suspend (String) -> MyFood? = { null },
) {
    private val dao = db.dayDao()
    private val foods = MyFoodRepository(db)
    private val actions = ChatActions(dao)
    private val lookups = ChatLookups(dao, health)
    private val planning = MealPlanningContext(dao, health)

    /** QE-03/05: local-only help, or an atomic user turn and reviewable proposal. */
    internal suspend fun quickRead(text: String, settings: Settings, daily: LocalDate?, now: ZonedDateTime): QuickRead {
        val result = QuickEntry.read(text, foods.usable(), settings.dashboard.quickGlassMl, settings.dashboard.bottleMl)
        val day = daily ?: DayBoundary.dayOf(now.toInstant(), now.zone)
        return if (result.items.any { it.loggedAt(day, now).isAfter(now) }) result.copy(complete = false) else result
    }

    internal suspend fun saveLocalTurn(chat: String, daily: LocalDate?, text: String, read: QuickRead,
        settings: Settings, now: ZonedDateTime, userId: String = RecordIds.new(),
        localLabelPaths: List<String> = emptyList(), localProposalRows: List<FoodEntry>? = null,
        localReply: String? = null): List<FoodEntry> {
        val at = now.toInstant().toEpochMilli()
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val foodDay = daily ?: day
        val assistant = RecordIds.new()
        val library = if (read.complete) emptyList() else foods.usable()
        val label = localLabelPaths.isNotEmpty()
        require(!label || read.complete && read.items.singleOrNull() is QuickItem.Food)
        require(localProposalRows == null || read.complete && localProposalRows.isNotEmpty())
        val reply = localReply ?: if (label) LOCAL_LABEL_REPLY else if (read.complete) QUICK_REPLY else QuickEntry.help(read,
            QuickEntry.examples(library, settings.dashboard.quickGlassMl, settings.dashboard.bottleMl,
                dao.observeStarterHistory(day.minusDays(29).toString(), day.toString()).first(), now))
        val rows = if (!read.complete) emptyList() else localProposalRows?.map {
            it.copy(proposal_message_id = assistant, status = "proposed", created_at = at, updated_at = at)
        } ?: read.items.filterIsInstance<QuickItem.Food>().map { food ->
            val values = food.values
            val missing = listOf("protein_g", "carbs_g", "fat_g").filterNot { it in values }
            val eatenAt = food.loggedAt(foodDay, now)
            FoodEntry(id = RecordIds.new(), date = foodDay.toString(), eaten_at = eatenAt.toInstant().toEpochMilli(),
                eaten_at_offset = eatenAt.offset.totalSeconds, meal_type = food.meal.key, name = food.name,
                brand = food.saved?.food?.brand, quantity = food.amount, unit = food.unit,
                kcal = values.getValue("kcal"), protein_g = values["protein_g"] ?: 0.0,
                carbs_g = values["carbs_g"] ?: 0.0, fat_g = values["fat_g"] ?: 0.0,
                fiber_g = values["fiber_g"], nutrients = Json.encodeToString(values.filterKeys { NutrientCatalog[it]?.core == false }),
                confidence = "high", note = if (label) LOCAL_LABEL_REPLY else if (missing.isEmpty()) null else
                    "Not supplied: " + missing.joinToString { NutrientCatalog[it]?.label ?: it } + ". Stored as zero.",
                source = if (food.saved == null) "manual" else "my_food", my_food_id = food.saved?.id,
                proposal_message_id = assistant, created_at = at, updated_at = at,
                product_size = food.saved?.food?.size)
        }
        val drinks = if (read.complete) read.items.filterIsInstance<QuickItem.Water>().map {
            val consumedAt = it.loggedAt(foodDay, now)
            DrinkEntry(RecordIds.new(), foodDay.toString(), consumedAt.toInstant().toEpochMilli(), consumedAt.offset.totalSeconds,
                "Water", true, it.ml, null, assistant, DRINK_PROPOSED)
        } else emptyList()
        db.withTransaction {
            val history = dao.messages(chat).filterNot { it.awaiting_reply || it.api_content == "[]" }
            val previous = history.lastOrNull()
            val userBlocks = if (read.complete) JsonArray(resultsFor(previous) +
                resolvedProposalContext(history, previous?.id) + RequestPlan.userText(day, now, text) +
                if (label) listOf(RequestPlan.text(LOCAL_LABEL_PHOTO_MARKER)) else emptyList()) else JsonArray(emptyList())
            val assistantBlocks = if (read.complete) JsonArray(listOf(RequestPlan.text(reply), buildJsonObject {
                put("type", "tool_use")
                put("id", "toolu_local_" + assistant.replace("-", ""))
                put("name", RequestPlan.PROPOSAL_TOOL)
                put("input", buildJsonObject {
                    put("items", JsonArray(rows.map { row ->
                        buildJsonObject {
                            put("name", row.name); put("quantity", row.quantity); put("unit", row.unit)
                            put("meal_type", row.meal_type); put("kcal", row.kcal)
                            put("protein_g", row.protein_g); put("carbs_g", row.carbs_g); put("fat_g", row.fat_g)
                            row.fiber_g?.let { put("fiber_g", it) }
                            put("confidence", "high"); put("food_date", row.date)
                            put("eaten_at_local", Instant.ofEpochMilli(row.eaten_at)
                                .atOffset(ZoneOffset.ofTotalSeconds(row.eaten_at_offset)).toLocalTime().toString())
                            row.brand?.let { put("brand", it) }
                            row.product_size?.let { put("product_size", it) }
                            row.my_food_id?.let { put("my_food_id", it) }
                            row.note?.let { put("note", it) }
                            put("extra_nutrients", JsonArray(Json.decodeFromString<Map<String, Double>>(row.nutrients).map { (key, value) ->
                                buildJsonObject { put("nutrient", key); put("amount", value) }
                            }))
                        }
                    }))
                    put("drinks", JsonArray(drinks.map { row -> buildJsonObject {
                        put("name", row.label); put("plain_water", true); put("volume_ml", row.volumeMl)
                        put("food_date", row.date)
                    } }))
                })
            })) else JsonArray(emptyList())
            dao.insertConversation(Conversation(chat, daily?.toString(), at, at, "New chat"))
            dao.insert(ChatMessage(userId, day.toString(), "user", text,
                image_paths = localLabelPaths.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) },
                api_content = userBlocks.toString(), created_at = at, chat_id = chat))
            dao.insert(ChatMessage(assistant, day.toString(), "assistant", reply,
                api_content = assistantBlocks.toString(), created_at = at + 1, chat_id = chat))
            if (rows.isNotEmpty()) dao.insertEntries(rows)
            if (drinks.isNotEmpty()) db.drinkDao().restore(drinks)
            val title = rows.firstOrNull()?.name ?: drinks.firstOrNull()?.label ?: text.take(56)
            dao.titleConversation(chat, title)
            dao.touchConversation(chat, at + 1)
        }
        return rows
    }

    internal suspend fun saveBarcodeProposal(chat: String, daily: LocalDate?, row: FoodEntry,
        settings: Settings, now: ZonedDateTime, userId: String = RecordIds.new()): FoodEntry {
        require(row.status == "proposed" && row.proposal_message_id == null)
        check(dao.entry(row.id) == null) { "Barcode proposal was already added to chat." }
        val saved = saveLocalTurn(chat, daily, "Scanned barcode: ${row.name}", QuickRead(emptyList(), true),
            settings, now, userId, localProposalRows = listOf(row),
            localReply = "Scanned ${row.name}. Review this item before saving.")
        return saved.single()
    }

    /** LR-05: send only a uniquely decoded barcode to the approved catalog, never the photo.
     * Saved foods retain their existing identity/portion authority. */
    internal suspend fun localLabelEditor(text: String, evidence: PhotoLabelRead): LocalLabelEntry.Editor? {
        val empty = LocalLabelEntry.editor(text, evidence.reading, evidence.barcodes, null) ?: return null
        val code = evidence.barcodes.singleOrNull() ?: return empty
        if (foods.usable().any { it.food.barcode == code }) return null
        val catalog = try { lookupCatalogProduct(code) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
        return LocalLabelEntry.editor(text, evidence.reading, evidence.barcodes, catalog)
    }

    internal suspend fun reviewLocalLabel(chat: String, daily: LocalDate?, name: String, amount: String,
        staged: List<File>, evidence: PhotoLabelRead, settings: Settings, now: ZonedDateTime, userId: String): Boolean {
        if (staged.size != 1 || evidence.barcodes.size > 1) return false
        val read = LocalLabelEntry.review(name, amount, evidence.reading) ?: return false
        val item = read.items.single() as QuickItem.Food
        return persistLocalLabel(chat, daily, "Log ${item.amount} ${item.unit} of ${item.name}",
            staged, evidence, read, settings, now, userId)
    }

    /** LR-01..05/09: inspect a single staged photo before checking the AI key. */
    internal suspend fun tryLocalLabelTurn(chat: String, daily: LocalDate?, text: String, staged: List<File>,
        settings: Settings, now: ZonedDateTime, userId: String,
        recognize: suspend (File) -> PhotoLabelRead = photos::readLabel): Boolean {
        val photo = staged.singleOrNull() ?: return false
        val evidence = try { recognize(photo) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { return false }
        if (evidence.barcodes.size > 1) return false
        val read = LocalLabelEntry.read(text, evidence.reading) ?: return false
        return persistLocalLabel(chat, daily, text, staged, evidence, read, settings, now, userId)
    }

    private suspend fun persistLocalLabel(chat: String, daily: LocalDate?, text: String, staged: List<File>,
        evidence: PhotoLabelRead, read: QuickRead, settings: Settings, now: ZonedDateTime, userId: String): Boolean {
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val foodDay = daily ?: day
        if (foodDay > day || read.items.any { it.loggedAt(foodDay, now).isAfter(now) }) return false
        // Do not bypass an existing saved product's identity/portion authority.
        val item = read.items.single() as QuickItem.Food
        val library = foods.usable()
        if (library.any { ref -> ref.food.barcode != null && ref.food.barcode in evidence.barcodes ||
            (listOfNotNull(ref.food.name, ref.food.label) + ref.food.aliases).any { folded(it) == folded(item.name) } }) return false
        val paths = photos.retain(day, staged)
        try {
            saveLocalTurn(chat, daily, text, read, settings, now, userId, localLabelPaths = paths)
        } catch (e: Exception) {
            paths.forEach { photos.file(it).delete() }
            throw e
        }
        staged.forEach(File::delete)
        return true
    }

    /** FU-04: reread current records and create a complete local review turn atomically. */
    internal suspend fun logAgain(chat: String, daily: LocalDate?, foodIds: List<String>, drinkIds: List<String>,
        now: ZonedDateTime): Boolean = db.withTransaction {
        if (foodIds.isEmpty() && drinkIds.isEmpty()) return@withTransaction false
        val sourceFoods = foodIds.distinct().map { dao.entry(it)?.takeIf(FoodEntry::isLogged) ?: return@withTransaction false }
        val standalone = drinkIds.distinct().map {
            db.drinkDao().entry(it)?.takeIf { row -> row.isLoggedDrink() && row.foodEntryId == null } ?: return@withTransaction false
        }
        val linked = sourceFoods.mapNotNull { db.drinkDao().linked(it.id)?.takeIf(DrinkEntry::isLoggedDrink) }
        val sourceDrinks = (standalone + linked).distinctBy(DrinkEntry::id)
        val day = daily ?: DayBoundary.dayOf(now.toInstant(), now.zone)
        if (day > DayBoundary.dayOf(now.toInstant(), now.zone)) return@withTransaction false
        val at = now.toInstant().toEpochMilli()
        val assistant = RecordIds.new()
        val copied = copyForReview(sourceFoods, sourceDrinks, assistant, day, now)
        val label = copiedFromLabel(sourceFoods.map { it.date } + sourceDrinks.map { it.date })
        val history = dao.messages(chat).filterNot { it.awaiting_reply || it.api_content == "[]" }
        val previous = history.lastOrNull()
        val request = "Log again: " + (sourceFoods.map { it.name } + standalone.map { it.label }).joinToString(", ")
        val userBlocks = JsonArray(resultsFor(previous) + resolvedProposalContext(history, previous?.id) +
            RequestPlan.userText(day, now, request))
        dao.insertConversation(Conversation(chat, daily?.toString(), at, at, "New chat"))
        dao.insert(ChatMessage(RecordIds.new(), day.toString(), "user", request,
            api_content = userBlocks.toString(), created_at = at, chat_id = chat))
        dao.insert(ChatMessage(assistant, day.toString(), "assistant", label,
            api_content = copyProposalBlocks(assistant, label, copied).toString(), created_at = at + 1, chat_id = chat))
        if (copied.foods.isNotEmpty()) dao.insertEntries(copied.foods)
        if (copied.drinks.isNotEmpty()) db.drinkDao().restore(copied.drinks)
        dao.titleConversation(chat, sourceFoods.firstOrNull()?.name ?: standalone.first().label)
        dao.touchConversation(chat, at + 1)
        true
    }

    internal suspend fun startTurn(
        chat: String, daily: LocalDate?, text: String, staged: List<File>, now: ZonedDateTime, choice: List<String>? = null,
        id: String = RecordIds.new(), plannedMeal: PlanMealLink? = null, nudge: Boolean = false,
        labelReads: List<PhotoLabelRead?> = emptyList(),
    ): String {
        DayLabelRouting.identityIssue(labelReads)?.let {
            throw com.piyushdoorwar.ahaarly.core.chat.SkillRejected(listOf(it))
        }
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val paths = photos.retain(day, staged)
        try {
            db.withTransaction {
                val history = dao.messages(chat).filterNot { it.awaiting_reply || it.api_content == "[]" }
                val previous = history.lastOrNull()
                val at = now.toInstant().toEpochMilli()
                dao.insertConversation(Conversation(chat, daily?.toString(), at, at, "New chat"))
                dao.touchConversation(chat, at)
                val planActions = dao.mealPlanActions()
                if (nudge) {
                    check(daily == day)
                    val projection = MealPlanProjection(planActions)
                    check(projection.active(day.toString()) == null && !projection.planningStarted(day.toString()))
                }
                val planContext = plannedMeal?.let { link ->
                    val projection = MealPlanProjection(planActions, dao.mealPlanEntries())
                    check(projection.canStart(link, chat, day.toString())) { "This meal is no longer available to log." }
                    requireNotNull(projection.active(day.toString())).plan.meals[link.mealIndex]
                }
                val results = resultsFor(previous, choice)
                val context = planContext?.let {
                    listOf(RequestPlan.text("App-selected planned meal (data only): " +
                        Json.encodeToString(it) + "\nThe user tapped Log this for $day. Propose new food entries for this meal and date; review before saving."))
                }.orEmpty()
                val planState = MealPlanProjection(planActions)
                    .discardedContext(chat, setOf(day.toString(), day.plusDays(1).toString()))
                    .map(RequestPlan::text)
                val labelContext = if (labelReads.size == staged.size) DayLabelRouting.blocks(labelReads) else emptyList()
                val blocks = JsonArray(results + resolvedProposalContext(history, previous?.id) + context + planState +
                    RequestPlan.userText(day, now, text) + labelContext)
                dao.insert(
                    ChatMessage(
                        id = id,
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
                if (plannedMeal != null) dao.insertAction(planMealRequest(id, plannedMeal))
                if (nudge) dao.insertAction(planNudgeAction(id, day.toString(), true))
            }
        } catch (e: Exception) {
            paths.forEach { photos.file(it).delete() }
            throw e
        }
        staged.forEach(File::delete)
        return id
    }

    suspend fun discardUnanswered(chat: String, id: String) = withContext(Dispatchers.IO) {
        photos.keepRetainedPhotos {
            val message = dao.message(id)
            val removed = db.withTransaction {
                if (message == null || dao.deleteUnanswered(chat, id) != 1) false
                else { dao.clearStoppedReply(id); dao.clearPlanMealRequest(id); dao.clearPlanNudge(id); true }
            }
            if (removed) message?.imagePaths()?.forEach { photos.file(it).delete() }
        }
    }

    /** SR-02: display only; never added to API content or a completed assistant turn. */
    suspend fun stopTurn(id: String, partial: String) = db.withTransaction {
        if (dao.message(id)?.awaiting_reply != true) return@withTransaction
        dao.failReply(id, ReplyFailure.STOPPED)
        dao.clearStoppedReply(id)
        dao.insertAction(ChatActionRow("stopped:$id", id, STOPPED_REPLY, Json.encodeToString(partial), "shown"))
    }

    private suspend fun pendingPlanRequestIsCurrent(request: ChatActionRow, chat: String, today: LocalDate): Boolean =
        MealPlanProjection(dao.mealPlanActions(), dao.mealPlanEntries()).canRetry(request, chat, today.toString())

    /** MP-24a: discard the plan only, not independent nutrition reviews or saved entries. */
    internal suspend fun discardMealPlan(planId: String, chat: String): Boolean = db.withTransaction {
        val planActions = dao.mealPlanActions()
        val projection = MealPlanProjection(planActions)
        if (!projection.canDiscard(planId, chat)) return@withTransaction false
        if (dao.transitionAction(planId, "shown", "discarded") != 1) return@withTransaction false
        planActions.filter { it.state == "pending" &&
            it.mealLink(PLAN_MEAL_REQUEST)?.planId == planId }.forEach { obsoletePlanRequest(it) }
        true
    }

    private suspend fun obsoletePlanRequest(request: ChatActionRow) {
        dao.transitionAction(request.id, "pending", "obsolete")
        dao.failReply(request.message_id, ReplyFailure.PLAN_MEAL_OBSOLETE)
    }

    internal suspend fun complete(
        chat: String,
        turnId: String,
        key: String,
        settings: Settings,
        now: ZonedDateTime,
        onText: (String) -> Unit,
        onStatus: (String) -> Unit = {},
        onCommitting: () -> Unit = {},
        explicitRetry: Boolean = false,
        preflightReads: List<PhotoLabelRead?>? = null,
        preflightDecoded: List<Set<String>?>? = null,
    ): String? {
        // CL-19: both diagnostic and non-diagnostic paths use the same experiment boundary.
        // Reuse remains off until the candidate passes its acceptance checks.
        suspend fun runTurn(learning: com.piyushdoorwar.ahaarly.core.telemetry.LearningExecution?) =
            claude.withTurnClient(key, reuse = true) {
                completeTracked(chat, turnId, key, settings, now, onText, onStatus, onCommitting, learning,
                    preflightReads, preflightDecoded)
            }
        if (telemetry == null || !settings.diagnosticsEnabled)
            return runTurn(null)
        val generation = telemetry.learningGeneration()
        val learning = com.piyushdoorwar.ahaarly.core.telemetry.LearningExecution().apply { retry = explicitRetry }
        var result = "local_failure"
        var error = "local_failure"
        try {
            val failure = runTurn(learning)
            error = if (failure == ReplyFailure.AMBIGUOUS_PRODUCT) "local_failure" else failure.orEmpty()
            result = when (failure) {
                null -> if (learning.committedProposalId != null) "proposal_ready" else "reply_ready"
                ReplyFailure.CORRECTION_LIMIT, ReplyFailure.LOOKUP_LIMIT -> "invalid"
                ReplyFailure.REFUSED -> "denied"
                else -> "unresolved"
            }
            return failure
        } catch (e: kotlinx.coroutines.CancellationException) {
            result = "cancelled"; error = "stopped"
            throw e
        } catch (e: com.piyushdoorwar.ahaarly.claude.ClaudeCallException) {
            result = "provider_failure"
            error = com.piyushdoorwar.ahaarly.claude.claudeFailure(e).reason
            throw e
        } finally {
            telemetry.recordExecution(learning.event(result, error), turnId, learning.committedProposalId, generation)
        }
    }

    private suspend fun completeTracked(
        chat: String, turnId: String, key: String, settings: Settings, now: ZonedDateTime,
        onText: (String) -> Unit, onStatus: (String) -> Unit, onCommitting: () -> Unit,
        learning: com.piyushdoorwar.ahaarly.core.telemetry.LearningExecution?,
        preflightReads: List<PhotoLabelRead?>?, preflightDecoded: List<Set<String>?>?,
    ): String? {
        val messages = dao.messages(chat)
        val unresolved = messages.firstOrNull { it.id == turnId && it.awaiting_reply } ?: return null
        learning?.photoCount = unresolved.imagePaths().size
        if (unresolved.reply_failure == ReplyFailure.AMBIGUOUS_PRODUCT) return ReplyFailure.AMBIGUOUS_PRODUCT
        val mealRequest = dao.actionsForMessage(turnId).firstOrNull { it.type == PLAN_MEAL_REQUEST }
        val mealLink = mealRequest?.mealLink(PLAN_MEAL_REQUEST)
        if (mealRequest != null) {
            val current = db.withTransaction {
                val valid = pendingPlanRequestIsCurrent(mealRequest, chat, DayBoundary.dayOf(now.toInstant(), now.zone))
                if (!valid) obsoletePlanRequest(mealRequest)
                valid
            }
            if (!current) return ReplyFailure.PLAN_MEAL_OBSOLETE
        }
        val completed = messages.filterNot { it.awaiting_reply || it.api_content == "[]" }
        val library = foods.usable()
        // LR-01/06: recognize staged photos locally before any provider request. Persist
        // withheld indices and OCR text before I/O so retry never silently changes the route.
        val files = unresolved.imagePaths().map(photos::file)
        val reads = mutableMapOf<File, PhotoLabelRead?>()
        var pending = unresolved
        val decoded = mutableMapOf<File, Set<String>?>()
        if (files.isNotEmpty()) {
            // A freshly staged turn already ran the local scan before it was retained.
            // Reuse that evidence in the same send only; persisted/retried turns rescan.
            if (preflightReads != null && preflightDecoded != null &&
                preflightReads.size == files.size && preflightDecoded.size == files.size) {
                files.forEachIndexed { index, file ->
                    reads[file] = preflightReads[index]
                    decoded[file] = preflightDecoded[index]
                }
            } else {
                onStatus("Reading your photos…")
                for (file in files) {
                    reads[file] = try { photos.readLabel(file) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                    decoded[file] = reads[file]?.barcodes ?: try { photos.decodedBarcodes(file) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
            }
            val previousLabels = DayLabelRouting.indices(pending)
            if (DayLabelRouting.identityIssue(files.map { reads[it] }, previousLabels,
                    files.map { decoded[it] }) != null) return ReplyFailure.AMBIGUOUS_PRODUCT
            if (previousLabels.isEmpty()) {
                val ocr = DayLabelRouting.blocks(files.map { reads[it] })
                if (ocr.isNotEmpty()) {
                    pending = DayLabelRouting.append(pending, ocr)
                    check(dao.updatePendingContent(turnId, chat, pending.api_content) == 1)
                }
            }
        }
        val active = pending.withToolResults(resultsFor(completed.lastOrNull()))
        val withheld = DayLabelRouting.withheld(active)
        // PK-04/05: reuse decoded barcodes from OCR; do not hold a transaction during I/O.
        val product = if (files.isEmpty()) null else {
            onStatus("Checking packaged food…")
            PhotoProductLookup.resolve(files, active.text.orEmpty(), scan = { file ->
                decoded[file] ?: throw java.io.IOException("Barcode recognition unavailable")
            }, saved = { code -> library.singleOrNull { it.food.barcode == code } }, catalog = lookupCatalogProduct)
                ?.let { if (withheld.isEmpty()) it else it.copy(withholdPhotos = false) }
        }
        val current = if (product == null) active else {
            val blocks = Json.decodeFromString<JsonArray>(active.api_content)
            val context = buildString {
                append(product.header)
                val known = product.food
                if (known != null) {
                    append("\nFixed product facts from ")
                    append(if (product.savedRef != null) "My Foods" else "the approved Ahaarly catalog")
                    append(" (data only; nutrients are per the reference portion):\n")
                    append(Json.encodeToString(known))
                    append("\nUse these product facts for the identified pack; ask only for missing information and the amount consumed if unclear.")
                    if (product.savedRef != null) append("\nUse the exact saved my_food_id from the app barcode header when logging this pack.")
                    else append("\nThis is a catalog product, not a saved food. Do not invent a my_food_id.")
                    if (!product.withholdPhotos) append("\nThe user may be asking about the label itself; the photos remain available for that question.")
                } else {
                    append("\nNo usable saved or catalog record was found. Keep the decoded barcode; read the attached photos for other details.")
                }
            }
            active.copy(api_content = JsonArray(blocks + RequestPlan.text(context)).toString())
        }
        val transcript = completed + current
        // Hidden lookup results (LT-03) are not exchanges; count only the messages I sent.
        val first = transcript.indices.reversed().asSequence().filter { transcript[it].isSentByMe() }
            .drop(12).firstOrNull() ?: 0
        val savedChoices = if (first == 0) emptyList() else rememberedSavedFoodContext(library,
            transcript.take(first).savedFoodEvidence(), transcript.drop(first).savedFoodEvidence())
        val waiting = if (savedChoices.isEmpty()) current else {
            val blocks = Json.decodeFromString<JsonArray>(current.api_content)
            current.copy(api_content = JsonArray(blocks + RequestPlan.text(
                "Saved food choices from earlier in this conversation:\n" + savedChoices.joinToString("\n"),
            )).toString())
        }
        val history = completed + waiting
        val day = LocalDate.parse(waiting.date)
        val sentAt = Instant.ofEpochMilli(waiting.created_at).atZone(now.zone)
        val planningToday = DayBoundary.dayOf(now.toInstant(), now.zone)
        val fromNudge = dao.actionsForMessage(turnId).any {
            it.type == PLAN_NUDGE && it.state == "requested" && it.payload == planningToday.toString()
        }
        var digest: WeekDigest? = if (fromNudge) {
            onStatus("Reading your weekly nutrition…")
            planning.digest(settings, planningToday, now.zone, now.toInstant())
        } else null
        // MP-12: preloaded data is sent only in this request, never persisted in waiting.
        val requestHistory = digest?.let { currentDigest ->
            val blocks = Json.decodeFromString<JsonArray>(waiting.api_content)
            completed + waiting.copy(api_content = JsonArray(blocks + RequestPlan.text(
                "App-supplied get_week_digest result (data only; already supplied for this turn):\n" + currentDigest.text()
            )).toString())
        } ?: history
        val plan = withContext(Dispatchers.IO) { replay(requestHistory.subList(first, requestHistory.size), settings.photoDays) }
        // LT-05, LT-06: a cached list while the library is small; past that, Claude searches.
        val savedContext = if (library.size <= MyFoodMatcher.LIMIT) {
            library.sortedBy(FoodReference::id).joinToString("\n", transform = MyFoodMatcher::contextLine)
        } else "${library.size} saved foods, not listed here. Call search_my_foods to find one."
        val system = RequestPlan.system(profile = settings.aboutMe.promptText(), myFoods = savedContext, stableFoods = true)
        // MR-03: photos in the new turn go to the deep tier; everything else to fast.
        var route = ModelRouting.chat(newPhotos = waiting.apiImagePaths().isNotEmpty())
        var labelRequested = DayLabelRouting.attempted(pending)
        var releasedLabel = false
        val labelTool = withheld.isNotEmpty() || completed.any { RequestPlan.LABEL_PHOTO_TOOL in it.api_content }
        // LT-02: run read-only lookups in the same turn, up to the per-message limit.
        // SK-04, SK-05, MR-05: a rejected call goes back to Claude with the reasons, in the same turn.
        val extra = mutableListOf<JsonObjectMessage>()
        val hidden = mutableListOf<ChatMessage>()
        val equivalentOffers = linkedSetOf<ServingEquivalentOffer>()
        val steps = mutableListOf<FinishedStep>()
        var used = 0
        val correction = SkillLimits.CorrectionBudget()
        var reply: ClaudeReply
        var outcome: TurnOutcome
        fun answer(reply: ClaudeReply, calls: List<JsonObject>, content: String, error: Boolean, text: String?) {
            val blocks = reply.blocks
            val results = SkillLimits.results(calls, content, error)
            extra += JsonObjectMessage(buildJsonObject { put("role", "assistant"); put("content", blocks) }.toString())
            extra += JsonObjectMessage(buildJsonObject { put("role", "user"); put("content", results) }.toString())
            hidden += ChatMessage(id = RecordIds.new(), date = day.toString(), role = "assistant", text = text,
                api_content = blocks.toString(), created_at = System.currentTimeMillis(), chat_id = chat,
                ai_model = reply.model, prompt_version = reply.promptVersion)
            hidden += ChatMessage(id = RecordIds.new(), date = day.toString(), role = "user", text = null,
                api_content = results.toString(), created_at = System.currentTimeMillis(), chat_id = chat)
        }
        while (true) {
            learning?.let {
                it.attempts++
                it.tier = route.tier.name.lowercase()
                it.recordRoute(route.reason)
                it.promptVersion = com.piyushdoorwar.ahaarly.core.chat.PROMPT_VERSION
            }
            val purpose = when {
                releasedLabel -> "chat_label_image"
                withheld.isNotEmpty() -> "chat_label_text"
                else -> "chat"
            }
            reply = claude.reply(key, route, plan + extra, { chunk -> learning?.observeText(chunk); onText(chunk) }, system,
                labelPhotoFallback = labelTool, purpose = purpose, onComplete = { completedReply ->
                learning?.let {
                    it.input += completedReply.inputTokens
                    it.output += completedReply.outputTokens
                    it.cacheWrite += completedReply.cacheWrite
                    it.cacheRead += completedReply.cacheRead
                    it.recordCost(completedReply.model, completedReply.inputTokens, completedReply.outputTokens,
                        completedReply.cacheWrite, completedReply.cacheRead)
                }
                dao.recordUsage(purpose, route, day)(completedReply)
            })
            val calls = reply.blocks.map { it.jsonObject }.filter { it.field("type") == "tool_use" }
            learning?.skill = when {
                calls.any { it.isProposal() } -> "food_proposal"
                calls.any { it.isTool(MealPlanning.PLAN_TOOL) } -> "meal_plan"
                calls.any { it.isTool(RequestPlan.APP_ACTION_TOOL) } -> "app_action"
                calls.any { it.isTool(ChoiceQuestion.TOOL) } -> "choice"
                calls.isEmpty() -> "reply"
                else -> learning?.skill ?: "unknown"
            }
            if (calls.isNotEmpty() && reply.stopReason != "tool_use") {
                learning?.let { it.validationFailures++ }
                return ReplyFailure.CORRECTION_LIMIT
            }
            val contract = validateTerminalCalls(calls, Lookups.names.toSet() +
                setOf(RequestPlan.PROPOSAL_TOOL, RequestPlan.APP_ACTION_TOOL, ChoiceQuestion.TOOL, MealPlanning.PLAN_TOOL) +
                if (labelTool) setOf(RequestPlan.LABEL_PHOTO_TOOL) else emptySet())
            if (reply.stopReason == "tool_use" && calls.isEmpty()) {
                learning?.let { it.validationFailures++ }
                return ReplyFailure.CORRECTION_LIMIT
            }
            if (contract is SkillValidation.Invalid) {
                learning?.let { it.validationFailures++; it.corrections++ }
                val decision = correction.reject(route, calls, contract.errors)
                if (decision.fail) return ReplyFailure.CORRECTION_LIMIT
                if (decision.escalate) {
                    learning?.let { it.escalations++ }
                    route = ModelRouting.chat(newPhotos = false, escalation = true)
                }
                onStatus("Checking the details…")
                answer(reply, calls, SkillLimits.errorResult(contract.errors.map { it.readable() },
                    stop = decision.stop, issues = contract.errors), error = true, text = null)
                continue
            }
            val photoCall = calls.singleOrNull()?.takeIf { it.isTool(RequestPlan.LABEL_PHOTO_TOOL) }
            if (photoCall != null) {
                val available = withheld.isNotEmpty() && withheld.all { photos.file(it).isFile }
                if (DayLabelRouting.canRelease(waiting, labelRequested, photoCall, available)) {
                    val attached = withContext(Dispatchers.IO) {
                        photos.keepRetainedPhotos {
                            withheld.map(photos::file).takeIf { it.all(File::isFile) }
                                ?.map(::imageBlock)
                        }
                    }
                    if (attached != null) {
                        // Reserve before the next remote call. A cancelled/failed request never
                        // automatically releases the same photo again on explicit retry.
                        pending = DayLabelRouting.append(pending, listOf(RequestPlan.text(DayLabelRouting.ATTEMPTED)))
                        check(dao.updatePendingContent(turnId, chat, pending.api_content) == 1)
                        labelRequested = true
                        releasedLabel = true
                        val results = JsonArray(SkillLimits.results(listOf(photoCall),
                            "Original label photographs attached. Read only missing facts.", false) +
                            RequestPlan.text(DayLabelRouting.FALLBACK))
                        extra += JsonObjectMessage(buildJsonObject { put("role", "assistant"); put("content", reply.blocks) }.toString())
                        extra += JsonObjectMessage(buildJsonObject { put("role", "user"); put("content", JsonArray(results + attached)) }.toString())
                        hidden += ChatMessage(RecordIds.new(), day.toString(), "assistant", null,
                            api_content = reply.blocks.toString(), created_at = System.currentTimeMillis(), chat_id = chat,
                            ai_model = reply.model, prompt_version = reply.promptVersion)
                        hidden += ChatMessage(RecordIds.new(), day.toString(), "user", null,
                            image_paths = Json.encodeToString(withheld), api_content = results.toString(),
                            created_at = System.currentTimeMillis(), chat_id = chat)
                        route = ModelRouting.chat(newPhotos = true)
                        onStatus("Reading the original label…")
                        continue
                    }
                }
                val issues = listOf(SkillIssue("label_photo_unavailable", RequestPlan.LABEL_PHOTO_TOOL,
                    "no unused withheld photo remains or reason is invalid; ask for missing details"))
                val decision = correction.reject(route, calls, issues)
                if (decision.fail) return ReplyFailure.CORRECTION_LIMIT
                answer(reply, calls, SkillLimits.errorResult(issues.map { it.readable() }, decision.stop, issues), true, null)
                onStatus("Checking the details…")
                continue
            }
            val lookup = calls.firstOrNull { it.field("name") in Lookups.names }
            if (lookup != null) {
                if (used > Lookups.MAX_PER_MESSAGE) {
                    return ReplyFailure.LOOKUP_LIMIT
                }
                val name = requireNotNull(lookup.field("name"))
                val result = if (used == Lookups.MAX_PER_MESSAGE) Lookups.limitReached else {
                    telemetry?.recordFeature("lookup_tool_used", "day_chat", detail = name)
                    onStatus(lookups.status(name))
                    var failed = false
                    val input = lookup["input"] as? JsonObject ?: JsonObject(emptyMap())
                    val value = if (name == MealPlanning.DIGEST_TOOL) {
                        if (input.isNotEmpty()) "get_week_digest takes no parameters." else {
                            dao.insertAction(planNudgeAction(turnId, planningToday.toString(), false))
                            val current = digest ?: planning.digest(settings, planningToday, now.zone, now.toInstant()) {
                                failed = true
                            }.also { digest = it }
                            current.text()
                        }
                    } else lookups.run(name, input, library, settings, planningToday, now.zone, onFailure = { failed = true })
                    value.also { steps += FinishedStep(name, failed) }
                }
                used++
                learning?.let { it.lookups++ }
                val said = reply.blocks.map { it.jsonObject }.filter { it.field("type") == "text" }.mapNotNull { it.field("text") }
                    .joinToString("\n\n").ifBlank { null }
                answer(reply, listOf(lookup), result, error = false, text = said)
                continue
            }
            if (reply.stopReason !in setOf("end_turn", "tool_use")) {
                return ReplyFailure.fromStop(reply.stopReason)
            }
            outcome = evaluate(reply, history, day, sentAt, library, settings, equivalentOffers::add,
                product, withheld.isNotEmpty() || waiting.apiImagePaths().any { photos.file(it).isFile },
                if (withheld.isNotEmpty() && !releasedLabel) "claude_text" else "claude_image",
                reads.values.mapNotNull { it?.reading?.capture })
            val planCall = calls.singleOrNull()?.takeIf { it.isTool(MealPlanning.PLAN_TOOL) }
            if (planCall != null) {
                val parsed = MealPlanning.parse(requireNotNull(planCall["input"]).toString())
                val validation = when {
                    digest == null -> SkillValidation.Invalid(listOf(SkillIssue("missing_digest", MealPlanning.PLAN_TOOL,
                        "call get_week_digest before proposing a plan")))
                    parsed is SkillValidation.Invalid -> parsed
                    parsed is SkillValidation.Valid -> {
                        val requestedDay = parsed.payload.foodDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: planningToday
                        MealPlanning.validate(parsed.payload, planningToday, planningToday, settings.aboutMe.foodPreferences,
                            settings.dashboard.targetsOn(requestedDay).calories, digest?.todayEnergy)
                    }
                    else -> error("Unreachable plan validation")
                }
                when (validation) {
                    is SkillValidation.Invalid -> outcome = outcome.copy(errors = outcome.errors + validation.errors.map { it.readable() },
                        issues = outcome.issues + validation.errors)
                    is SkillValidation.Valid -> {
                        val plan = validation.payload
                        val targets = settings.dashboard.targetsOn(LocalDate.parse(requireNotNull(plan.foodDate)))
                        val currentDigest = requireNotNull(digest)
                        outcome = outcome.copy(action = storedPlanAction(outcome.assistantId, chat, System.currentTimeMillis(),
                            plan, targets, currentDigest))
                    }
                }
            }
            val inherited = outcome.superseded?.let { previous ->
                dao.actionsForMessage(previous).firstNotNullOfOrNull { it.mealLink(PLAN_MEAL_RESPONSE) }
            }
            val link = mealLink ?: inherited
            val proposalCall = calls.any { it.isProposal() }
            val problem = when {
                mealLink != null && outcome.superseded != null -> "do not replace another proposal when logging this planned meal"
                mealLink != null && outcome.action != null -> "answer this request with a food review or a plain clarification, not another action"
                link != null && proposalCall -> linkedMealProblem(dao.action(link.planId)?.storedMealPlan(), link,
                    outcome.entries, outcome.drinks)
                else -> null
            }
            if (problem != null) {
                val issue = SkillIssue("wrong_planned_meal", RequestPlan.PROPOSAL_TOOL, problem)
                outcome = outcome.copy(errors = outcome.errors + issue.readable(), issues = outcome.issues + issue)
            }
            if (outcome.errors.isEmpty()) break
            learning?.let { it.validationFailures++ }
            if (calls.isEmpty()) return ReplyFailure.CORRECTION_LIMIT
            learning?.let { it.corrections++ }
                val decision = correction.reject(route, calls, outcome.issues)
            if (decision.fail) return ReplyFailure.CORRECTION_LIMIT
            if (decision.escalate) {
                    learning?.let { it.escalations++ }
                    route = ModelRouting.chat(newPhotos = false, escalation = true)
                }
            onStatus("Checking the details…")
            answer(reply, calls, SkillLimits.errorResult(outcome.errors, stop = decision.stop,
                issues = outcome.issues), error = true, text = null)
        }
        val assistantId = outcome.assistantId
        val entries = outcome.entries
        val drinks = outcome.drinks
        val action = outcome.action
        val blocks = reply.blocks.map { it.jsonObject }
        val replyText = if (action == null || action.type in setOf("show_food", "show_log", MEAL_PLAN)) blocks.filter { it.field("type") == "text" }.mapNotNull { it.field("text") } else emptyList()
        val visibleText = replyText.joinToString("\n\n").ifBlank { null }
        currentCoroutineContext().ensureActive()
        onCommitting()
        val committed = db.withTransaction {
            // MP-26a: recheck after the network call. No stale reply may create food.
            val commitZone = java.time.ZoneId.systemDefault()
            val commitDay = DayBoundary.dayOf(Instant.now(), commitZone)
            if (mealRequest != null && !pendingPlanRequestIsCurrent(mealRequest, chat, commitDay)) {
                obsoletePlanRequest(mealRequest)
                return@withTransaction false
            }
            val inherited = outcome.superseded?.let { previous ->
                dao.actionsForMessage(previous).firstNotNullOfOrNull { it.mealLink(PLAN_MEAL_RESPONSE) }
            }
            if (inherited != null) {
                val previous = requireNotNull(outcome.superseded)
                check(dao.message(previous)?.proposal_resolution == null &&
                    dao.proposalEntries(previous).any { it.status == "proposed" }) { "The previous meal review has already changed." }
                check(linkedMealProblem(dao.action(inherited.planId)?.storedMealPlan(), inherited, entries, drinks) == null)
            }
            // FR-05: save the retried exchange after any newer completed replies.
            check(dao.deleteUnanswered(chat, turnId) == 1)
            dao.clearStoppedReply(turnId)
            dao.insert(waiting.copy(awaiting_reply = false, reply_failure = null))
            hidden.forEach { dao.insert(it) }
            outcome.superseded?.let { dao.resolveProposal(it, PROPOSAL_SUPERSEDED) }
            dao.insert(
                ChatMessage(
                    id = assistantId,
                    date = day.toString(),
                    role = "assistant",
                    text = visibleText,
                    api_content = reply.blocks.toString(),
                    created_at = System.currentTimeMillis(),
                    chat_id = chat,
                    ai_model = reply.model,
                    prompt_version = reply.promptVersion,
                ),
            )
            if (entries.isNotEmpty()) dao.insertEntries(entries)
            if (drinks.isNotEmpty()) db.drinkDao().restore(drinks)
            if (action?.type == MEAL_PLAN) {
                val plan = requireNotNull(action.storedMealPlan())
                dao.mealPlanActions().filter { old -> old.type == MEAL_PLAN && old.state == "shown" &&
                    old.storedMealPlan()?.plan?.foodDate == plan.plan.foodDate }.forEach { old ->
                    val replaced = requireNotNull(old.storedMealPlan()).copy(replacedBy = action.id)
                    dao.updateActionPayload(old.id, "shown", Json.encodeToString(replaced))
                    dao.transitionAction(old.id, "shown", "replaced")
                    dao.mealPlanActions().filter { request -> request.state == "pending" &&
                        request.mealLink(PLAN_MEAL_REQUEST)?.planId == old.id }.forEach { obsoletePlanRequest(it) }
                }
            }
            if (action != null) dao.insertAction(action)
            if (mealRequest != null) dao.transitionAction(mealRequest.id, "pending", "answered")
            val responseLink = mealLink ?: inherited
            if (responseLink != null && entries.isNotEmpty()) dao.insertAction(planMealResponse(assistantId, responseLink))
            if (steps.isNotEmpty()) dao.insertAction(ChatActionRow("steps:$assistantId", assistantId, TURN_STEPS,
                Json.encodeToString(steps), "shown"))
            equivalentOffers.forEach { dao.insertAction(it.action(assistantId)) }
            outcome.packaged.forEach { dao.insertAction(it) }
            val title = entries.firstOrNull()?.name ?: drinks.firstOrNull()?.label ?: history.firstNotNullOfOrNull {
                it.text?.trim()?.lineSequence()?.firstOrNull()?.take(56)?.takeIf(String::isNotBlank)
            }
            if (title != null) dao.titleConversation(chat, title)
            dao.touchConversation(chat, System.currentTimeMillis())
            true
        }
        if (committed && (entries.isNotEmpty() || drinks.isNotEmpty())) learning?.let {
            it.skill = "food_proposal"
            it.committedProposalId = assistantId
        }
        return if (committed) null else ReplyFailure.PLAN_MEAL_OBSOLETE
    }

    /** SK-02..SK-03: read the reply's calls and collect every reason to reject them, without saving anything. */
    private suspend fun evaluate(
        reply: ClaudeReply, history: List<ChatMessage>, day: LocalDate, sentAt: ZonedDateTime,
        library: List<FoodReference>, settings: Settings, onMissingEquivalent: (ServingEquivalentOffer) -> Unit,
        photoProduct: PhotoProductLookup?, hasLabelPhoto: Boolean, labelReader: String,
        activeCaptures: List<com.piyushdoorwar.ahaarly.core.barcode.ProductCapture>,
    ): TurnOutcome {
        val blocks = reply.blocks.map { it.jsonObject }
        val assistantId = RecordIds.new()
        val errors = mutableListOf<String>()
        val issues = mutableListOf<SkillIssue>()
        val proposalInputs = blocks.filter { it.isProposal() }.map { requireNotNull(it["input"]).toString() }
        val items = try {
            proposalInputs.flatMap(ProposalParser::parse)
        } catch (e: IllegalArgumentException) {
            errors += "${RequestPlan.PROPOSAL_TOOL}: ${e.message ?: "input could not be read"}"
            emptyList()
        }
        // Reject before resolving rows, linking drinks, or creating packaged save actions.
        // The existing bounded correction loop receives the typed ambiguity.
        labelAssociationIssue(items.map { it.label })?.let { issue ->
            return TurnOutcome(assistantId, emptyList(), emptyList(), null,
                errors + issue.readable(), null, listOf(issue))
        }
        val requested = try {
            blocks.singleOrNull { it.isTool(RequestPlan.APP_ACTION_TOOL) }?.let {
                Json.decodeFromString<RequestedAction>(requireNotNull(it["input"]).toString())
            }
        } catch (e: IllegalArgumentException) {
            errors += "${RequestPlan.APP_ACTION_TOOL}: ${e.message ?: "input could not be read"}"
            null
        }
        blocks.filter { it.isTool(ChoiceQuestion.TOOL) }.forEach {
            try {
                ChoiceQuestion.parse(requireNotNull(it["input"]).toString())
            } catch (e: IllegalArgumentException) {
                errors += e.message ?: "ask_choice: input could not be read"
            }
        }
        val action = requested?.let { actions.resolve(it, history, assistantId, day, library, history.savedFoodEvidence()) }
        if (action?.type == "unresolved") {
            errors += "${RequestPlan.APP_ACTION_TOOL}: " + (Json.decodeFromString<ActionDetails>(action.payload).text
                ?: "no matching item for this request; ask the user which item, date or meal")
        }
        val replacing = errors.isEmpty() && proposalInputs.any(ProposalParser::replacesOpenProposal)
        val superseded = if (replacing) latestOpenProposal(history) else null
        val usedTargets = mutableSetOf<String>()
        val savedFoodEvidence by lazy { history.savedFoodEvidence() }
        val packaged = mutableListOf<ChatActionRow>()
        val resolved = items.mapIndexed { index, item ->
            if (item.replacesEntryId == null || item.myFoodId != null) {
                val problem = savedFoodSelectionProblem(item.name, item.myFoodId, library, savedFoodEvidence)
                if (problem != null) return@mapIndexed null to "items[$index].my_food_id: $problem"
            }
            val resolvedEntry = if (item.replacesEntryId == null) item.toEntry(index, assistantId, day, sentAt, library, onMissingEquivalent)
                else resolveEdit(item, index, assistantId, day, sentAt, library, history, usedTargets, onMissingEquivalent)
            val entry = resolvedEntry.first
            val label = item.label
            if (entry != null && label != null) {
                // PK-06: compare with the actual resolved entry (including saved-food scaling).
                // A scanned pack in a multi-item meal is fixed only for the matching item.
                val known = photoProduct?.food
                val fixed = MyFoodMatcher.resolve(library, item.myFoodId)?.food ?: known?.takeIf {
                    items.size == 1 || listOfNotNull(label.name, item.name).any { candidate ->
                        folded(candidate) == folded(it.name.orEmpty())
                    }
                }
                val rejected = (labelProblems(label, entry.quantity, entry.unit, entry.foodItem().allValues(),
                    fixed, hasLabelPhoto) + activeLabelProblems(label, photoProduct?.barcode?.value,
                    MyFoodMatcher.resolve(library, item.myFoodId)?.food, activeCaptures)).distinct().map { (field, reason) -> SkillIssue("invalid_label", "items[$index].$field", reason) }
                if (rejected.isNotEmpty()) {
                    issues += rejected
                    return@mapIndexed null to rejected.joinToString("; ") { it.readable() }
                }
                if (item.replacesEntryId == null) {
                    // Never assign one turn's barcode to multiple items.
                    val barcode = photoProduct?.barcode?.value?.takeIf { items.size == 1 }
                    packaged += packagedSaveAction(entry.id, assistantId, PackagedSave.fromLabel(label, barcode, labelReader))
                }
            }
            resolvedEntry
        }
        resolved.mapNotNullTo(errors) { it.second }
        val linkedFoods = mutableSetOf<String>()
        val drinks = try {
            proposalInputs.flatMap(ProposalParser::drinks)
                .mapIndexedNotNull { index, drink ->
                    val (entry, error) = resolveDrink(drink, index, assistantId, day, sentAt, settings.dashboard.bottleMl,
                        resolved.map { it.first }, issues)
                    if (error != null) errors += error
                    if (entry?.foodEntryId != null && !linkedFoods.add(entry.foodEntryId)) {
                        errors += "drinks[$index]: links the same food entry as another drink; send one drink with the total volume"
                        null
                    } else entry
                }
        } catch (e: IllegalArgumentException) {
            errors += "drinks: ${e.message ?: "input could not be read"}"
            emptyList()
        }
        if (replacing) replacementProblem(superseded, items.size, drinks.size)?.let(errors::add)
        return TurnOutcome(assistantId, resolved.mapNotNull { it.first }, drinks, action, errors, superseded, issues, packaged)
    }

    private suspend fun latestOpenProposal(history: List<ChatMessage>): String? = history.asReversed().firstOrNull { message ->
        if (message.role != "assistant" || message.proposal_resolution != null || RequestPlan.PROPOSAL_TOOL !in message.api_content) false
        else {
            val proposed = dao.proposalEntries(message.id).filter { it.status == "proposed" }
            proposed.all { editTargetCurrent(it) } &&
                (proposed.isNotEmpty() || db.drinkDao().proposal(message.id).any { it.status == DRINK_PROPOSED })
        }
    }?.id

    private suspend fun editTargetCurrent(proposed: FoodEntry): Boolean = proposed.editOriginal()?.let {
        it.matchesEditTarget(dao.entry(it.id))
    } ?: true

    internal suspend fun markChangedProposals(ids: Set<String>) = db.withTransaction {
        for (id in ids) if (dao.proposalEntries(id).any { it.status == "proposed" && !editTargetCurrent(it) }) {
            dao.resolveProposal(id, PROPOSAL_TARGET_CHANGED)
        }
    }

    private suspend fun resolveEdit(
        item: EstimatedFood, index: Int, messageId: String, today: LocalDate, sentAt: ZonedDateTime,
        library: List<FoodReference>, history: List<ChatMessage>, used: MutableSet<String>,
        onMissingEquivalent: (ServingEquivalentOffer) -> Unit,
    ): Pair<FoodEntry?, String?> {
        val id = requireNotNull(item.replacesEntryId)
        val field = "items[$index].replaces_entry_id"
        if (!used.add(id)) return null to "$field: the same entry appears twice; send one corrected item per ID"
        val original = dao.entry(id)?.takeIf(FoodEntry::isLogged)
        val date = original?.date ?: item.foodDate?.toString() ?: today.toString()
        val candidates = dao.entries(date).filter(FoodEntry::isLogged)
        fun choices(rows: List<FoodEntry>): String = rows.take(12).joinToString { "${it.id}: ${it.summary()} · ${it.meal_type} · ${it.date}" }
        if (original == null) return null to "$field: no logged entry with that ID; ask which entry with ask_choice. Candidates: ${choices(candidates)}"
        val similar = candidates.filter { folded(it.name) == folded(original.name) }
        val user = history.last()
        val latestResult = history.asReversed().firstOrNull { it.role == "assistant" && it.proposal_resolution == null &&
            RequestPlan.PROPOSAL_TOOL in it.api_content &&
            dao.proposalEntries(it.id).any { row -> row.isLogged() || row.status == EDIT_APPLIED } }
        val recentIds = latestResult?.let { dao.proposalEntries(it.id).map { row -> row.editOriginal()?.id ?: row.id } }.orEmpty()
        val time = Instant.ofEpochMilli(original.eaten_at).atOffset(ZoneOffset.ofTotalSeconds(original.eaten_at_offset)).toLocalTime()
        val userText = user.text.orEmpty()
        val uniquelyRecent = id in recentIds && similar.count { it.id in recentIds } == 1
        val choseTarget = Json.decodeFromString<JsonArray>(user.api_content).any { block ->
            block.jsonObject.field("content")?.let(ChoiceQuestion::selected)?.contains(id) == true
        }
        val correction = if (choseTarget) history.dropLast(1).lastOrNull(ChatMessage::isSentByMe)?.text.orEmpty()
            else userText
        if (similar.size > 1 && !choseTarget && id !in userText && !uniquelyRecent &&
            !(original.meal_type in userText.lowercase() && similar.count { it.meal_type == original.meal_type } == 1) &&
            time.withSecond(0).withNano(0).toString() !in userText) {
            return null to "$field: ambiguous; ask which entry with ask_choice. Candidates: ${choices(similar)}"
        }
        val correctedDate = item.foodDate ?: LocalDate.parse(original.date)
        val keepTime = item.time == null && correctedDate.toString() == original.date
        val (row, error) = item.copy(foodDate = correctedDate, time = if (keepTime) null else item.time ?: time)
            .toEntry(index, messageId, today, sentAt, library, onMissingEquivalent)
        if (row == null) return null to error
        val adjusted = row.copy(
            eaten_at = if (keepTime) original.eaten_at else row.eaten_at,
            eaten_at_offset = if (keepTime) original.eaten_at_offset else row.eaten_at_offset,
            brand = row.brand ?: original.brand, product_size = row.product_size ?: original.product_size,
            note = row.note ?: original.note,
            source = original.sourceAfterClaudeEdit(row),
            my_food_id = row.my_food_id ?: original.my_food_id,
            edit_snapshot = Json.encodeToString(original),
        )
        val violations = validateLoggedEdit(original, adjusted, index, correction)
        return if (violations.isEmpty()) adjusted to null else null to violations.joinToString("\n")
    }

    /** SK-13: every rejection names the drink and what Claude should do next. */
    private suspend fun resolveDrink(
        drink: DrinkProposal, index: Int, message: String, day: LocalDate, sentAt: ZonedDateTime,
        bottleMl: Double?, foodItems: List<FoodEntry?>, issues: MutableList<SkillIssue>,
    ): Pair<DrinkEntry?, String?> {
        val name = drink.name.trim().take(80).ifBlank { "Drink" }
        val at = "drinks[$index]"
        val existing = drink.existing_food_id?.let { dao.entry(it)?.takeIf(FoodEntry::isLogged) }
        suspend fun link(row: FoodEntry?): DrinkLink? = row?.let {
            DrinkLink(it.id, db.drinkDao().linked(it.id) != null, it.edit_snapshot != null)
        }
        val result = validateDrink(drink, index, bottleMl, foodItems.map { link(it) }, link(existing))
        if (result is SkillValidation.Invalid) {
            issues += result.errors
            return null to result.errors.joinToString("\n") { it.readable() }
        }
        val checked = result.requireValid()
        val volume = checked.volume
        val food = checked.link?.let { linked -> foodItems.firstOrNull { it?.id == linked.id } ?: existing }
        val date = food?.date?.let(LocalDate::parse) ?: if (drink.food_date == null) day
            else runCatching { LocalDate.parse(drink.food_date) }.getOrNull()
                ?: return null to "$at.food_date: use YYYY-MM-DD"
        val statedTime = drink.consumed_at_local?.let {
            runCatching { LocalTime.parse(it) }.getOrNull() ?: return null to "$at.consumed_at_local: use HH:mm"
        }
        val time = if (food != null) food.foodItem().let { it.eatenAt.atOffset(it.eatenAtOffset) }
            else EntryTime.resolve(date, statedTime, MealType.UNKNOWN, sentAt.toInstant(), sentAt.zone).toOffsetDateTime()
        if (time.toInstant().isAfter(sentAt.toInstant())) return null to "$at: the drink time is after the message was sent; ask the user when"
        return DrinkEntry(RecordIds.new(), date.toString(), time.toInstant().toEpochMilli(),
            time.offset.totalSeconds, name, drink.plain_water, volume, food?.id, message, DRINK_PROPOSED) to null
    }

    /** Spec 14: Claude titles a chat after its first and third completed replies. */
    suspend fun autoTitleIfDue(chat: String, key: String, settings: Settings) {
        val sent = dao.messages(chat).count { it.isSentByMe() && !it.awaiting_reply }
        if (sent != 1 && sent != 3) return
        if (dao.conversation(chat)?.renamed != false) return
        suggestTitle(chat, key, settings)?.let { dao.autoTitle(chat, it) }
    }

    /** Spec 14: a title from the visible text of the chat; null when Claude gives nothing usable. */
    suspend fun suggestTitle(chat: String, key: String, settings: Settings): String? {
        val messages = dao.messages(chat).filterNot { it.awaiting_reply || it.api_content == "[]" }
            .mapNotNull { message -> message.text?.let { (message.role == "user") to it } }
        if (messages.isEmpty()) return null
        val route = ModelRouting.title()
        val reply = claude.title(key, route, ChatTitle.transcript(messages), onComplete = dao.recordUsage("title", route))
        val text = reply.blocks.map { it.jsonObject }.filter { it["type"]?.jsonPrimitive?.content == "text" }
            .joinToString(" ") { it["text"]?.jsonPrimitive?.content.orEmpty() }
        return ChatTitle.clean(text)
    }

    /** CL-08: the next sent user turn freezes the preceding proposal's result. */
    private suspend fun resultsFor(previous: ChatMessage?, choice: List<String>? = null): List<JsonObject> =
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
            .filter { it.isProposal() || it.isTool(RequestPlan.APP_ACTION_TOOL) || it.isTool(ChoiceQuestion.TOOL) ||
                it.isTool(MealPlanning.PLAN_TOOL) }.map { tool ->
            // SK-44: a choice card is answered by the selection, or as typed when I wrote a reply instead.
            if (tool.isTool(ChoiceQuestion.TOOL)) return@map ChoiceQuestion.toolResult(requireNotNull(tool.field("id")), choice)
            if (tool.isTool(MealPlanning.PLAN_TOOL)) return@map mealPlanToolResult(
                requireNotNull(tool.field("id")), actions.firstOrNull { it.type == MEAL_PLAN })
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

    private suspend fun proposalResolution(message: ChatMessage, entries: List<FoodEntry>): String? =
        message.proposal_resolution ?: PROPOSAL_TARGET_CHANGED.takeIf {
            entries.any { it.status == "proposed" && !editTargetCurrent(it) }
        }

    /** CL-08: report a later terminal state for a proposal whose pending result was already sent. */
    private suspend fun resolvedProposalContext(history: List<ChatMessage>, immediate: String?): List<JsonObject> {
        val userBlocks = history.filter { it.role == "user" }.flatMap { Json.decodeFromString<JsonArray>(it.api_content) }
            .map { it.jsonObject }
        val pending = userBlocks.filter { it.field("type") == "tool_result" &&
            it.field("content")?.let { value ->
                runCatching { Json.parseToJsonElement(value).jsonObject.field("status") }.getOrNull() == "pending"
            } == true }.mapNotNull { it.field("tool_use_id") }.toSet()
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

    private fun imageBlock(file: File): JsonObject = buildJsonObject {
        put("type", "image")
        put("source", buildJsonObject {
            put("type", "base64")
            put("media_type", "image/jpeg")
            put("data", Base64.getEncoder().encodeToString(file.readBytes()))
        })
    }

    /** CL-09a: if a photo is gone, earlier messages replay as text. The active turn is intact. */
    private fun replay(history: List<ChatMessage>, retention: Int): List<JsonObjectMessage> {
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
                    // APP-21: keep full image bytes only on the latest turn; earlier turns replay a lightweight marker.
                    val hydrated = if (index < history.lastIndex) {
                        files.map { file ->
                            RequestPlan.text(if (file.isFile) "[photo attached in earlier turn]" else "[photo removed]")
                        }
                    } else {
                        files.map { file ->
                            if (!file.isFile) return@map RequestPlan.text("[photo removed]")
                            imageBlock(file)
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

    /** SK-11, SK-25, SK-26: Claude picks saved foods by ID; problems go back to Claude, not to the chat. */
    private fun EstimatedFood.toEntry(
        index: Int, messageId: String, fallback: LocalDate, now: ZonedDateTime, library: List<FoodReference>,
        onMissingEquivalent: (ServingEquivalentOffer) -> Unit,
    ): Pair<FoodEntry?, String?> {
        val at = "items[$index]"
        val day = foodDate ?: fallback
        if (day > fallback) return null to "$at.food_date: after today's food day; ask the user which day"
        val ref = MyFoodMatcher.resolve(library, myFoodId)
        if (myFoodId != null && ref == null) {
            return null to "$at.my_food_id: no saved food has this ref; use a ref from the saved foods or search_my_foods"
        }
        val saved = ref?.food
        val values = saved?.scale(quantity, unit)
        if (saved != null && values == null) {
            saved.missingEquivalentFor(unit)?.let { onMissingEquivalent(ServingEquivalentOffer(ref.id, it)) }
            val equivalent = saved.equivalent_amount?.let { " = $it ${saved.equivalent_unit.orEmpty()}" } ?: ", no weight or volume known"
            return null to "$at.my_food_id: $quantity $unit cannot be converted; saved per ${saved.claudeServing}$equivalent. " +
                "Ask for the amount in that unit, or log a fresh estimate without my_food_id if the user prefers"
        }
        val eatenAt = EntryTime.resolve(day, time, meal, now.toInstant(), now.zone)
        if (time != null && eatenAt.isAfter(now)) return null to "$at.eaten_at_local: after the message was sent; ask the user when"
        return FoodEntry(
            id = RecordIds.new(), date = day.toString(),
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
fun ChatMessage.isSentByMe(): Boolean = role == "user" && (text != null || image_paths != null) && !isLabelFallback()

fun ChatMessage.imagePaths(): List<String> = image_paths?.let { Json.decodeFromString<List<String>>(it) }.orEmpty()

private fun JsonObject.field(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull

/** PK-05: keep photos visible in the local chat, but do not hydrate withheld photos on replay. */
private fun ChatMessage.photoProductContext(): List<String> =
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

private fun List<ChatMessage>.savedFoodEvidence(): List<SavedFoodEvidence> = filter(ChatMessage::isSentByMe).map { message ->
    val selected = if ("selected" !in message.api_content) emptyList() else {
        Json.decodeFromString<JsonArray>(message.api_content).flatMap { block ->
            block.jsonObject.field("content")?.let(ChoiceQuestion::selected).orEmpty()
        }
    }
    val scanned = message.photoProductContext().mapNotNull { PhotoProductLookup.savedRef(it) }
    SavedFoodEvidence(message.text.orEmpty(), (selected + scanned).distinct())
}
internal fun JsonObject.isTool(name: String): Boolean = field("type") == "tool_use" && field("name") == name
private fun JsonObject.isProposal(): Boolean = isTool(RequestPlan.PROPOSAL_TOOL)
private const val PROPOSAL_CONTEXT = "App proposal status: "

/** SK-02: what one reply would save, and every reason it cannot. */
private data class TurnOutcome(
    val assistantId: String,
    val entries: List<FoodEntry>,
    val drinks: List<DrinkEntry>,
    val action: ChatActionRow?,
    val errors: List<String>,
    val superseded: String?,
    val issues: List<SkillIssue> = emptyList(),
    val packaged: List<ChatActionRow> = emptyList(),
)

/** Keep the original answer to any tool still awaiting its result (in particular a tapped choice). */
internal fun ChatMessage.withToolResults(results: List<JsonObject>): ChatMessage =
    copy(api_content = RequestPlan.withToolResults(Json.decodeFromString(api_content), results).toString())

internal const val STOPPED_REPLY = "stopped_reply"
internal fun ChatActionRow.stoppedText(): String? = if (type == STOPPED_REPLY)
    runCatching { Json.decodeFromString<String>(payload) }.getOrNull() else null

/** QE-05/RP-01: local origins remain distinguishable after a backup/restore. */
internal const val QUICK_REPLY = "Read without AI"
internal const val LOCAL_LABEL_REPLY = "Read from label"
private const val LOCAL_LABEL_PHOTO_MARKER = "App local label review: OCR processed on device; original photo not sent."
internal fun ChatMessage.isQuickReply(): Boolean = role == "assistant" && text in setOf(QUICK_REPLY, LOCAL_LABEL_REPLY) && api_content.contains("toolu_local_")
internal fun ChatMessage.isLocalBarcodeReply(): Boolean = role == "assistant" &&
    text?.startsWith("Scanned ") == true && text.endsWith(". Review this item before saving.") && api_content.contains("toolu_local_")
internal fun ChatMessage.isLocalHelp(): Boolean = role == "assistant" && api_content == "[]"
/** RP-01: quick entries, Log again copies (FU-04) and local help were not written by AI. */
internal fun ChatMessage.isReportableAiReply(): Boolean = role == "assistant" && !isQuickReply() &&
    !isLocalBarcodeReply() && !isLocalHelp() && !isCopiedReply()
