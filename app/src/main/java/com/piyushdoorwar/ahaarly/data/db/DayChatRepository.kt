package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.lookup.WebSearch
import com.piyushdoorwar.ahaarly.core.lookup.WebSearchCard
import com.piyushdoorwar.ahaarly.core.lookup.WebFood
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.barcode.PhotoProductLookup
import com.piyushdoorwar.ahaarly.core.barcode.CATALOG_READER
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.model.MyFood
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.claude.ClaudeReply
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.core.chat.ChatTitle
import com.piyushdoorwar.ahaarly.core.chat.MealPlanning
import com.piyushdoorwar.ahaarly.core.chat.WeekDigest
import com.piyushdoorwar.ahaarly.core.chat.QuickEntry
import com.piyushdoorwar.ahaarly.core.chat.QuickItem
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.chat.QuickRead
import com.piyushdoorwar.ahaarly.core.chat.LocalLabelEntry
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import kotlinx.coroutines.CancellationException
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ModelTier
import com.piyushdoorwar.ahaarly.core.chat.PhotoRouting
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
import com.piyushdoorwar.ahaarly.core.time.ChatDay
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.core.time.MealTime
import com.piyushdoorwar.ahaarly.core.chat.ChosenAmount
import com.piyushdoorwar.ahaarly.core.proposal.DrinkProposal
import com.piyushdoorwar.ahaarly.core.proposal.EstimatedFood
import com.piyushdoorwar.ahaarly.core.proposal.ProposalParser
import com.piyushdoorwar.ahaarly.core.allergen.IngredientText
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeProduct
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryHit
import com.piyushdoorwar.ahaarly.core.lookup.CatalogChat
import com.piyushdoorwar.ahaarly.core.allergen.isPackaged
import com.piyushdoorwar.ahaarly.core.proposal.activeLabelProblems
import com.piyushdoorwar.ahaarly.core.proposal.labelEaten
import com.piyushdoorwar.ahaarly.core.proposal.labelProblems
import com.piyushdoorwar.ahaarly.core.proposal.withLabelValues
import com.piyushdoorwar.ahaarly.core.proposal.labelAssociationIssue
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.core.dashboard.DrinkTurn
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

class DayChatRepository internal constructor(
    private val db: AhaarlyDatabase,
    private val photos: PhotoStore,
    private val claude: ClaudeService,
    health: HealthConnectGateway,
    private val telemetry: AppTelemetry? = null,
    private val lookupCatalogProduct: suspend (String) -> MyFood? = { null },
    catalogSearch: suspend (String) -> List<CatalogDiscoveryHit>? = { null },
    /** LT-09: the full approved row by barcode (SC-14); null when it cannot be read. */
    private val catalogRow: suspend (String) -> BarcodeProduct? = { null },
    /** MR-12: only a test passes anything else than what ships. */
    private val photoRouting: PhotoRouting = PhotoRouting.SHIPPED,
) {
    private val dao = db.dayDao()
    private val foods = MyFoodRepository(db)
    private val replayHelper = DayChatReplay(db, dao, photos, ::editTargetCurrent)
    private val actions = ChatActions(dao, db.drinkDao())
    private val lookups = ChatLookups(dao, db.drinkDao(), health, catalogSearch)
    private val planning = MealPlanningContext(dao, health)

    /** QE-03/05: local-only help, or an atomic user turn and reviewable proposal. */
    internal suspend fun quickRead(text: String, settings: Settings, daily: LocalDate?, now: ZonedDateTime): QuickRead {
        val result = QuickEntry.read(text, foods.usable(), settings.dashboard.quickGlassMl, settings.dashboard.bottleMl)
        val day = localFoodDay(text, daily, now)
        return if (result.items.any { it.loggedAt(day, now).isAfter(now) }) result.copy(complete = false) else result
    }

    /** NC-06, NC-07: the open chat's day, unless my words say it was just now. */
    private fun localFoodDay(words: String, daily: LocalDate?, at: ZonedDateTime): LocalDate =
        if (QuickEntry.saysJustNow(words)) ChatDay.of(at) else ChatDay.foodDay(daily, at)

    /** [opened] is when the editor behind this turn was opened (NC-19); [words] are mine when [text] was written for me. */
    internal suspend fun saveLocalTurn(chat: String, daily: LocalDate?, text: String, read: QuickRead,
        settings: Settings, now: ZonedDateTime, userId: String = RecordIds.new(),
        localLabelPaths: List<String> = emptyList(), localProposalRows: List<FoodEntry>? = null,
        localReply: String? = null, opened: ZonedDateTime = now, words: String = text): List<FoodEntry> {
        val at = now.toInstant().toEpochMilli()
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val foodDay = if (localProposalRows == null) localFoodDay(words, daily, opened) else ChatDay.foodDay(daily, now)
        val filedAt = ChatDay.filedAt(foodDay, opened, now)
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
            val eatenAt = food.loggedAt(foodDay, filedAt)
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
                product_size = food.saved?.food?.size,
                ingredients = food.saved?.food?.let { it.ingredients ?: "".takeIf { _ -> it.isPackaged } })
        }
        val waterDrinks = if (read.complete) read.items.filterIsInstance<QuickItem.Water>().map {
            val consumedAt = it.loggedAt(foodDay, filedAt)
            DrinkEntry(RecordIds.new(), foodDay.toString(), consumedAt.toInstant().toEpochMilli(), consumedAt.offset.totalSeconds,
                "Water", true, it.ml, null, assistant, DRINK_PROPOSED)
        } else emptyList()
        // DH-38, IR-15: only the saved On attribute adds a linked drink here; nothing is guessed from the text.
        val saved = when {
            !read.complete -> emptyList()
            localProposalRows != null -> foods.usable()
            else -> read.items.filterIsInstance<QuickItem.Food>().mapNotNull { it.saved }
        }
        val fluidItems = savedFluidDrinks(rows, saved, assistant)
        val drinks = waterDrinks + fluidItems.map { it.second }
        db.withTransaction {
            val history = dao.messages(chat).filterNot { it.awaiting_reply || it.api_content == "[]" }
            val previous = history.lastOrNull()
            val userBlocks = if (read.complete) JsonArray(resultsFor(previous) +
                resolvedProposalContext(history, previous?.id) + RequestPlan.userText(ChatDay.foodDay(daily, now), now, text) +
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
                    put("drinks", JsonArray(waterDrinks.map { row -> buildJsonObject {
                        put("name", row.label); put("plain_water", true); put("volume_ml", row.volumeMl)
                        put("food_date", row.date)
                    } } + fluidItems.map { (index, row) -> buildJsonObject {
                        put("name", row.label); put("plain_water", false); put("volume_ml", row.volumeMl)
                        put("food_item_index", index); put("food_date", row.date)
                    } }))
                })
            })) else JsonArray(emptyList())
            dao.insertConversation(Conversation(chat, daily?.toString(), at, at, "New chat"))
            insertMine(ChatMessage(userId, day.toString(), "user", text,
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

    /**
     * DH-46, DH-47: the local turn for a drink saved in the Add drink sheet. [chat] is the open chat
     * for the + menu; null uses the chat of the drink's own date (NC-05). Call it inside the drink's
     * transaction. Returns the reply's message id, which links the drink to the turn (DH-48).
     */
    internal suspend fun writeDrinkTurn(chat: String?, daily: LocalDate?, drink: DrinkEntry,
        chosenTime: LocalTime?, now: ZonedDateTime): String = db.withTransaction {
        val chatDay = if (chat == null) LocalDate.parse(drink.date) else daily
        val chatId = chat ?: ChatDay.id(LocalDate.parse(drink.date))
        val at = now.toInstant().toEpochMilli()
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val history = dao.messages(chatId).filterNot { it.awaiting_reply || it.api_content == "[]" }
        val previous = history.lastOrNull()
        val text = DrinkTurn.text(drink.label, drink.volumeMl, chosenTime)
        val userBlocks = JsonArray(resultsFor(previous) + resolvedProposalContext(history, previous?.id) +
            RequestPlan.userText(ChatDay.foodDay(chatDay, now), now, text))
        val assistant = RecordIds.new()
        val assistantBlocks = JsonArray(listOf(buildJsonObject {
            put("type", "tool_use")
            put("id", DrinkTurn.TOOL_ID_PREFIX + assistant.replace("-", ""))
            put("name", RequestPlan.PROPOSAL_TOOL)
            put("input", DrinkTurn.input(drink.label, drink.plainWater, drink.volumeMl, drink.date))
        }))
        dao.insertConversation(Conversation(chatId, chatDay?.toString(), at, at, "New chat"))
        insertMine(ChatMessage(RecordIds.new(), day.toString(), "user", text,
            api_content = userBlocks.toString(), created_at = at, chat_id = chatId))
        dao.insert(ChatMessage(assistant, day.toString(), "assistant", null,
            api_content = assistantBlocks.toString(), created_at = at + 1, chat_id = chatId))
        dao.titleConversation(chatId, drink.label)
        dao.touchConversation(chatId, at + 1)
        assistant
    }

    /**
     * MP-65: Add to today's log. A user message and a proposal made from the plan's own estimates are
     * added to today's chat with no Claude call; the review table still gates every write (CF-11).
     */
    internal suspend fun addPlannedMeal(slot: String, meal: com.piyushdoorwar.ahaarly.core.chat.PlannedMeal,
        settings: Settings, now: ZonedDateTime): String? {
        if (meal.items.isEmpty()) return null
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val at = now.toInstant().toEpochMilli()
        val rows = meal.items.map { item ->
            FoodEntry(id = RecordIds.new(), date = day.toString(), eaten_at = at, eaten_at_offset = now.offset.totalSeconds,
                meal_type = slot, name = "${item.name} (${item.portion})".take(120), brand = null, quantity = 1.0, unit = "serving",
                kcal = item.calories, protein_g = item.protein, carbs_g = item.carbohydrate, fat_g = item.fat,
                fiber_g = item.fiber, nutrients = "{}", confidence = "medium",
                note = "From your meal plan. Other nutrients are not estimated.", source = "manual",
                proposal_message_id = null, created_at = at, updated_at = at)
        }
        val text = "Had $slot as planned: " + meal.items.joinToString { it.name.lowercase() }
        return db.withTransaction {
            val key = planSlotKey(slot, day.toString())
            if (slotState(slot, day.toString(), dao.slotLinks(key), dao.slotEntries(key)) != PlanMealState.AVAILABLE)
                return@withTransaction null
            val saved = saveLocalTurn(ChatDay.id(day), day, text.take(200), QuickRead(emptyList(), true), settings, now,
                localProposalRows = rows, localReply = com.piyushdoorwar.ahaarly.core.chat.ChosenFood.PLAN_REPLY)
            val message = requireNotNull(saved.firstOrNull()?.proposal_message_id)
            dao.insertSlotLink(planSlotLink(message, slot, day.toString()))
            message
        }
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

    /**
     * CF-20, CF-21, CF-26: a food picked with Select food goes straight to its card, at the amount I had last time
     * and with the meal of the moment I chose it ([chosenAt]). NC-19: a picker [opened] before midnight keeps its day.
     */
    internal suspend fun chooseSavedFood(chat: String, daily: LocalDate?, ref: FoodReference, settings: Settings,
        chosenAt: ZonedDateTime, opened: ZonedDateTime = chosenAt): FoodEntry = db.withTransaction {
        val amount = requireNotNull(ChosenAmount.opening(ref.food, dao.lastLoggedAmount(ref.id))) { "This food cannot be logged yet." }
        val day = ChatDay.foodDay(daily, opened)
        val at = ChatDay.filedAt(day, opened, chosenAt)
        val row = requireNotNull(savedFoodEntry(ref.food, ref.id, day, amount.quantity, amount.unit,
            MealTime.suggested(day, at), null, at))
        saveChosenFood(chat, daily, row, settings, chosenAt)
    }

    /** MP-73: a food from My Foods or typed by hand becomes a local turn with one proposal row, no AI. */
    internal suspend fun saveChosenFood(chat: String, daily: LocalDate?, row: FoodEntry,
        settings: Settings, now: ZonedDateTime): FoodEntry {
        require(row.status == "proposed" && row.proposal_message_id == null)
        require(row.source == "my_food" || row.source == "manual")
        check(dao.entry(row.id) == null) { "This food was already added to the chat." }
        val text = com.piyushdoorwar.ahaarly.core.chat.ChosenFood.message(row.source, row.quantity, row.unit, row.name)
        val saved = saveLocalTurn(chat, daily, text, QuickRead(emptyList(), true), settings, now,
            localProposalRows = listOf(row),
            localReply = com.piyushdoorwar.ahaarly.core.chat.ChosenFood.reply(row.source))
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
        staged: List<File>, evidence: PhotoLabelRead, settings: Settings, now: ZonedDateTime, userId: String,
        opened: ZonedDateTime = now, words: String = ""): Boolean {
        if (staged.size != 1 || evidence.barcodes.size > 1) return false
        val read = LocalLabelEntry.review(name, amount, evidence.reading) ?: return false
        val item = read.items.single() as QuickItem.Food
        return persistLocalLabel(chat, daily, "Log ${item.amount} ${item.unit} of ${item.name}",
            staged, evidence, read, settings, now, userId, opened, words)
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
        evidence: PhotoLabelRead, read: QuickRead, settings: Settings, now: ZonedDateTime, userId: String,
        opened: ZonedDateTime = now, words: String = text): Boolean {
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val foodDay = localFoodDay(words, daily, opened)
        if (read.items.any { it.loggedAt(foodDay, ChatDay.filedAt(foodDay, opened, now)).isAfter(now) }) return false
        // Do not bypass an existing saved product's identity/portion authority.
        val item = read.items.single() as QuickItem.Food
        val library = foods.usable()
        if (library.any { ref -> ref.food.barcode != null && ref.food.barcode in evidence.barcodes ||
            (listOfNotNull(ref.food.name, ref.food.label) + ref.food.aliases).any { folded(it) == folded(item.name) } }) return false
        val paths = photos.retain(day, staged)
        try {
            saveLocalTurn(chat, daily, text, read, settings, now, userId, localLabelPaths = paths, opened = opened, words = words)
        } catch (e: Exception) {
            paths.forEach { photos.file(it).delete() }
            throw e
        }
        staged.forEach(File::delete)
        return true
    }

    /** FU-04: reread current records and create a complete local review turn atomically. */
    internal suspend fun logAgain(chat: String, daily: LocalDate?, foodIds: List<String>, drinkIds: List<String>,
        now: ZonedDateTime): Boolean = logAgainMessage(chat, daily, foodIds, drinkIds, now) != null

    /** The copied proposal's message, so the Food log can open its review (FL-21); null when an original is gone. */
    internal suspend fun logAgainMessage(chat: String, daily: LocalDate?, foodIds: List<String>, drinkIds: List<String>,
        now: ZonedDateTime): String? = db.withTransaction {
        if (foodIds.isEmpty() && drinkIds.isEmpty()) return@withTransaction null
        val sourceFoods = foodIds.distinct().map { dao.entry(it)?.takeIf(FoodEntry::isLogged) ?: return@withTransaction null }
        val standalone = drinkIds.distinct().map {
            db.drinkDao().entry(it)?.takeIf { row -> row.isLoggedDrink() && row.foodEntryId == null } ?: return@withTransaction null
        }
        val linked = sourceFoods.mapNotNull { db.drinkDao().linked(it.id)?.takeIf(DrinkEntry::isLoggedDrink) }
        val sourceDrinks = (standalone + linked).distinctBy(DrinkEntry::id)
        val day = ChatDay.foodDay(daily, now)
        val at = now.toInstant().toEpochMilli()
        val assistant = RecordIds.new()
        val copy = copyForReview(sourceFoods, sourceDrinks, assistant, day, now)
        val without = copy.foods.filter { food -> copy.drinks.none { it.foodEntryId == food.id } }
        val copied = copy.copy(drinks = copy.drinks + savedFluidDrinks(without, foods.usable(), assistant).map { it.second })
        val label = copiedFromLabel(sourceFoods.map { it.date } + sourceDrinks.map { it.date })
        val history = dao.messages(chat).filterNot { it.awaiting_reply || it.api_content == "[]" }
        val previous = history.lastOrNull()
        val request = "Log again: " + (sourceFoods.map { it.name } + standalone.map { it.label }).joinToString(", ")
        val userBlocks = JsonArray(resultsFor(previous) + resolvedProposalContext(history, previous?.id) +
            RequestPlan.userText(day, now, request))
        dao.insertConversation(Conversation(chat, daily?.toString(), at, at, "New chat"))
        insertMine(ChatMessage(RecordIds.new(), day.toString(), "user", request,
            api_content = userBlocks.toString(), created_at = at, chat_id = chat))
        dao.insert(ChatMessage(assistant, day.toString(), "assistant", label,
            api_content = copyProposalBlocks(assistant, label, copied).toString(), created_at = at + 1, chat_id = chat))
        if (copied.foods.isNotEmpty()) dao.insertEntries(copied.foods)
        if (copied.drinks.isNotEmpty()) db.drinkDao().restore(copied.drinks)
        dao.titleConversation(chat, sourceFoods.firstOrNull()?.name ?: standalone.first().label)
        dao.touchConversation(chat, at + 1)
        assistant
    }

    /** LT-16: every message of mine goes in through here, so a waiting search card stops waiting. */
    private suspend fun insertMine(message: ChatMessage) {
        dao.dismissWaitingSearch(message.chat_id)
        dao.insert(message)
    }

    internal suspend fun startTurn(
        chat: String, daily: LocalDate?, text: String, staged: List<File>, now: ZonedDateTime, choice: List<String>? = null,
        id: String = RecordIds.new(), plannedMeal: PlanMealLink? = null, nudge: Boolean = false,
        labelReads: List<PhotoLabelRead?> = emptyList(), change: ChangeReply? = null,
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
                    check(daily == ChatDay.of(now))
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
                // FU-09: the entries as logged now; my own words stay in their own block.
                val attached = change?.let {
                    val rows = dao.attachedEntries(it.ids)
                    if (rows.isEmpty()) throw AttachedEntriesGone()
                    listOf(ChangeReply.block(ChangeReply.title(rows.map(FoodEntry::name)), attachedItems(rows, db.drinkDao())))
                }.orEmpty()
                val blocks = JsonArray(results + resolvedProposalContext(history, previous?.id) + context + planState + attached +
                    RequestPlan.userText(ChatDay.foodDay(daily, day), now, text) + labelContext)
                insertMine(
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
    suspend fun stopTurn(id: String, partial: String, reason: String = ReplyFailure.STOPPED) = db.withTransaction {
        if (dao.message(id)?.awaiting_reply != true) return@withTransaction
        dao.failReply(id, reason)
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
            error = if (failure in setOf(ReplyFailure.AMBIGUOUS_PRODUCT, ReplyFailure.ENTRY_GONE)) "local_failure" else failure.orEmpty()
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
        val stored = messages.firstOrNull { it.id == turnId && it.awaiting_reply } ?: return null
        // FU-11: a retry sends the attached entries as they are logged now.
        val unresolved = stored.sentChange()?.let { sent ->
            val rows = dao.attachedEntries(sent.ids)
            if (rows.isEmpty()) return ReplyFailure.ENTRY_GONE
            val blocks = ChangeReply.replaceBlock(Json.decodeFromString(stored.api_content), attachedItems(rows, db.drinkDao())).toString()
            if (blocks == stored.api_content) stored else {
                check(dao.updatePendingContent(turnId, chat, blocks) == 1)
                stored.copy(api_content = blocks)
            }
        } ?: stored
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
        }
        // PK-04/05: reuse decoded barcodes from OCR; do not hold a transaction during I/O.
        val resolved = if (files.isEmpty()) null else {
            onStatus("Checking packaged food…")
            PhotoProductLookup.resolve(files, unresolved.text.orEmpty(), scan = { file ->
                decoded[file] ?: throw java.io.IOException("Barcode recognition unavailable")
            }, saved = { code -> library.singleOrNull { it.food.barcode == code } }, catalog = lookupCatalogProduct)
        }
        // LR-15, LR-16: choose per photo once, and keep the choice with the message.
        if (files.isNotEmpty() && !DayLabelRouting.decided(pending)) {
            val labels = DayLabelRouting.blocks(files.map { reads[it] }, fixedNutrition = resolved?.food != null)
            if (labels.isNotEmpty()) {
                pending = DayLabelRouting.append(pending, labels)
                check(dao.updatePendingContent(turnId, chat, pending.api_content) == 1)
            }
        }
        val active = pending.withToolResults(resultsFor(completed.lastOrNull()))
        val withheld = DayLabelRouting.withheld(active)
        // A message with a table follows its own photo labels, which a product match must not contradict.
        val product = resolved?.let { if (DayLabelRouting.decided(active)) it.copy(withholdPhotos = false) else it }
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
        // NC-10, NC-12: the day I sent it, and the food day its chat gives; neither changes with a later answer or Retry.
        val sentDay = LocalDate.parse(waiting.date)
        val day = ChatDay.foodDay(dao.conversation(chat)?.daily_date?.let(LocalDate::parse), sentDay)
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
        // CG-18: the calorie line follows the mode and, for an automatic goal, the Claude sharing choices.
        val profileText = settings.aboutMe.promptText(settings.claudeCalorieLine(planningToday), settings.claudeProteinLine(planningToday))
        val system = RequestPlan.system(profile = profileText, myFoods = savedContext, stableFoods = true)
        // MR-03, MR-12: photos in the new turn go to the tier of their kind; everything else to fast.
        val sentPhotos = waiting.apiImagePaths()
        var route = ModelRouting.chat(newPhotos = sentPhotos.isNotEmpty(),
            kind = DayLabelRouting.kind(sentPhotos.map { reads[photos.file(it)] }), photos = photoRouting)
        var labelRequested = DayLabelRouting.attempted(pending)
        var releasedLabel = false
        // LR-07a: only the message with a text-only photo; a later message gets the usual tools back.
        val labelTool = withheld.isNotEmpty()
        // LT-02: run read-only lookups in the same turn, up to the per-message limit.
        // SK-04, SK-05, MR-05: a rejected call goes back to Claude with the reasons, in the same turn.
        val extra = mutableListOf<JsonObjectMessage>()
        val hidden = mutableListOf<ChatMessage>()
        val equivalentOffers = linkedSetOf<ServingEquivalentOffer>()
        val steps = mutableListOf<FinishedStep>()
        var used = 0
        val correction = SkillLimits.CorrectionBudget()
        val limit = com.piyushdoorwar.ahaarly.core.chat.ReplyLimit()
        var reply: ClaudeReply
        var outcome: TurnOutcome
        fun answer(reply: ClaudeReply, calls: List<JsonObject>, content: String, error: Boolean, text: String?) {
            val blocks = reply.blocks
            val results = SkillLimits.results(calls, content, error)
            extra += JsonObjectMessage(buildJsonObject { put("role", "assistant"); put("content", blocks) }.toString())
            extra += JsonObjectMessage(buildJsonObject { put("role", "user"); put("content", results) }.toString())
            hidden += ChatMessage(id = RecordIds.new(), date = sentDay.toString(), role = "assistant", text = text,
                api_content = blocks.toString(), created_at = System.currentTimeMillis(), chat_id = chat,
                ai_model = reply.model, prompt_version = reply.promptVersion)
            hidden += ChatMessage(id = RecordIds.new(), date = sentDay.toString(), role = "user", text = null,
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
                releasedLabel || sentPhotos.isNotEmpty() && DayLabelRouting.decided(waiting) -> "chat_label_image"
                withheld.isNotEmpty() -> "chat_label_text"
                else -> "chat"
            }
            val withPhotos = sentPhotos.isNotEmpty() || releasedLabel
            reply = claude.reply(key, route, plan + extra, { chunk -> learning?.observeText(chunk); onText(chunk) }, system,
                labelPhotoFallback = labelTool, purpose = purpose,
                maxTokens = com.piyushdoorwar.ahaarly.core.chat.ReplyLimit.tokens(withPhotos), onComplete = { completedReply ->
                learning?.let {
                    it.input += completedReply.inputTokens
                    it.output += completedReply.outputTokens
                    it.cacheWrite += completedReply.cacheWrite
                    it.cacheRead += completedReply.cacheRead
                    it.recordCost(completedReply.model, completedReply.inputTokens, completedReply.outputTokens,
                        completedReply.cacheWrite, completedReply.cacheRead)
                }
                dao.recordUsage(purpose, route, sentDay)(completedReply)
            })
            if (limit.tryAgain(withPhotos, reply.stopReason)) {
                // CL-04a: also clears the dropped reply's text; Stop works before the second try.
                onStatus(com.piyushdoorwar.ahaarly.core.chat.ReplyPatience.WORKING_TEXT)
                currentCoroutineContext().ensureActive()
                continue
            }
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
                setOf(RequestPlan.PROPOSAL_TOOL, RequestPlan.APP_ACTION_TOOL, ChoiceQuestion.TOOL, MealPlanning.PLAN_TOOL, WebSearch.TOOL) +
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
                // LR-16: a missing file does not keep back the ones that remain.
                val available = withheld.any { photos.file(it).isFile }
                if (DayLabelRouting.canRelease(waiting, labelRequested, photoCall, available)) {
                    val (remaining, attached) = withContext(Dispatchers.IO) {
                        photos.keepRetainedPhotos {
                            val remaining = withheld.filter { photos.file(it).isFile }
                            remaining to remaining.map { imageBlock(photos.file(it)) }
                        }
                    }
                    if (attached.isNotEmpty()) {
                        // Reserve before the next remote call. A cancelled/failed request never
                        // automatically releases the same photo again on explicit retry.
                        pending = DayLabelRouting.append(pending, listOf(RequestPlan.text(DayLabelRouting.ATTEMPTED)))
                        check(dao.updatePendingContent(turnId, chat, pending.api_content) == 1)
                        labelRequested = true
                        releasedLabel = true
                        val results = JsonArray(SkillLimits.results(listOf(photoCall),
                            "Original label photographs attached. Read only missing facts.", false) +
                            RequestPlan.text(DayLabelRouting.FALLBACK) +
                            RequestPlan.text(DayLabelRouting.released(waiting, remaining.toSet())))
                        extra += JsonObjectMessage(buildJsonObject { put("role", "assistant"); put("content", reply.blocks) }.toString())
                        extra += JsonObjectMessage(buildJsonObject { put("role", "user"); put("content", JsonArray(results + attached)) }.toString())
                        hidden += ChatMessage(RecordIds.new(), day.toString(), "assistant", null,
                            api_content = reply.blocks.toString(), created_at = System.currentTimeMillis(), chat_id = chat,
                            ai_model = reply.model, prompt_version = reply.promptVersion)
                        hidden += ChatMessage(RecordIds.new(), day.toString(), "user", null,
                            image_paths = Json.encodeToString(remaining), api_content = results.toString(),
                            created_at = System.currentTimeMillis(), chat_id = chat)
                        route = ModelRouting.requestedLabel(route, photoRouting)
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
            outcome = evaluate(reply, history, day, sentDay, sentAt, library, settings, equivalentOffers::add,
                product, withheld.isNotEmpty() || waiting.apiImagePaths().any { photos.file(it).isFile },
                if (withheld.isNotEmpty() && !releasedLabel) "claude_text" else "claude_image",
                reads.values.mapNotNull { it?.reading?.capture },
                // LT-18: only barcodes this conversation was given may be filled from the catalog.
                (plan + extra).flatMapTo(mutableSetOf()) { CatalogChat.returnedBarcodes(it.toString()) } +
                    listOfNotNull(product?.barcode?.value),
                (plan + extra).flatMapTo(mutableSetOf()) { WebSearch.returnedUrls(it.toString()) },
                IngredientText.join(*reads.values.map { it?.text?.let(IngredientText::fromTranscript) }.toTypedArray()))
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
                            settings.dashboard.targetsOn(requestedDay).calories, settings.aboutMe.sex, digest?.todayEnergy)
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
        var drinks = outcome.drinks
        val action = outcome.action
        val blocks = reply.blocks.map { it.jsonObject }
        val replyText = if (action == null || action.type in setOf("show_food", "show_log", MEAL_PLAN, WebSearch.ACTION)) blocks.filter { it.field("type") == "text" }.mapNotNull { it.field("text") } else emptyList()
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
            // CL-08a: a turn added while this request ran (a Meal plan Add to today's log) now sits
            // before this one, so answer that turn's calls instead of the ones it already answered.
            val follows = dao.messages(chat).filterNot { it.awaiting_reply || it.api_content == "[]" }.lastOrNull()
            val saved = if (follows?.id == completed.lastOrNull()?.id) waiting
                else waiting.withToolResults(resultsFor(follows))
            check(dao.deleteUnanswered(chat, turnId) == 1)
            dao.clearStoppedReply(turnId)
            dao.insert(saved.copy(awaiting_reply = false, reply_failure = null))
            hidden.forEach { dao.insert(it) }
            // DH-35b: added once, as this card is first saved; the replaced card is read as it stands now.
            drinks = drinks + missingDrinks(entries, drinks, library, waiting.text.orEmpty(),
                outcome.superseded?.let { previous -> dao.proposalEntries(previous).filter { it.status == "proposed" } }.orEmpty(),
                outcome.superseded?.let { previous -> db.drinkDao().proposal(previous).filter { it.status == DRINK_PROPOSED } }.orEmpty())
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
        reply: ClaudeReply, history: List<ChatMessage>, day: LocalDate, latestDay: LocalDate, sentAt: ZonedDateTime,
        library: List<FoodReference>, settings: Settings, onMissingEquivalent: (ServingEquivalentOffer) -> Unit,
        photoProduct: PhotoProductLookup?, hasLabelPhoto: Boolean, labelReader: String,
        activeCaptures: List<com.piyushdoorwar.ahaarly.core.barcode.ProductCapture>,
        catalogBarcodes: Set<String>,
        webPages: Set<String>,
        photoIngredients: String? = null,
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
        // LT-12, LT-14: a web search only ever becomes a card for me to tap.
        val search = blocks.singleOrNull { it.isTool(WebSearch.TOOL) }?.let { call ->
            val query = (call["input"] as? JsonObject)?.field("query")?.trim().orEmpty()
            val previous = history.lastOrNull { it.role == "assistant" }
            val problem = WebSearch.problem(query)
                ?: "request_web_search: one search per message; answer with what you have".takeIf {
                    previous != null && dao.actionsForMessage(previous.id).any { it.type == WebSearch.ACTION && it.state == "done" }
                }
            if (problem != null) {
                errors += problem
                null
            } else ChatActionRow("${WebSearch.ACTION}:$assistantId", assistantId, WebSearch.ACTION,
                Json.encodeToString(WebSearchCard(query)))
        }
        val targets = AttachedTargets.of(history)
        val action = search ?: requested?.let { actions.resolve(it, history, assistantId, day, library, history.savedFoodEvidence(), targets, latestDay) }
        if (action?.type == "unresolved") {
            errors += "${RequestPlan.APP_ACTION_TOOL}: " + (Json.decodeFromString<ActionDetails>(action.payload).text
                ?: "no matching item for this request; ask the user which item, date or meal")
        }
        // SK-70: before any row is resolved, so the one reason Claude gets is the one that matters.
        val proposedDrinks = runCatching { proposalInputs.flatMap(ProposalParser::drinks) }.getOrDefault(emptyList())
        attachedTargetIssue(targets, items, proposedDrinks)?.takeIf { errors.isEmpty() }?.let { issue ->
            return TurnOutcome(assistantId, emptyList(), emptyList(), null, listOf(issue.readable()), null, listOf(issue))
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
            // LT-09: a catalog item takes the approved row's numbers; whatever Claude wrote is ignored.
            if (item.basis == "web" && item.sourceUrl !in webPages)
                return@mapIndexed null to "items[$index].source_url: use the page the web search returned"
            var row: BarcodeProduct? = null
            var filled = item
            if (item.basis == "catalog" && item.myFoodId == null) {
                val code = item.catalogBarcode?.takeIf { it in catalogBarcodes }
                    ?: return@mapIndexed null to "items[$index].catalog_barcode: use a barcode that search_catalog returned"
                row = try { catalogRow(code) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                val found = row ?: return@mapIndexed null to
                    "items[$index].catalog_barcode: the catalog row could not be read; try once more or use another source"
                val values = CatalogChat.scale(found, item.quantity, item.unit) ?: return@mapIndexed null to
                    "items[$index].unit: give the amount in grams or millilitres for this catalog product"
                filled = item.copy(
                    name = found.product.name ?: item.name, brand = found.product.brand ?: item.brand,
                    size = found.product.quantity ?: item.size,
                    kcal = values["kcal"], protein = values["protein_g"], carbs = values["carbs_g"], fat = values["fat_g"],
                    fibre = values["fiber_g"],
                    extras = values.filterKeys { NutrientCatalog[it]?.core == false },
                )
            }
            // PK-06a: a saved food or a catalog row keeps its stored values; Claude's own come from the label.
            val label = item.label
            val labelValues = label?.let { labelEaten(it, item.quantity, item.unit) }
            val estimated = item.myFoodId == null && row == null
            if (labelValues != null && estimated) filled = filled.withLabelValues(labelValues)
            val resolvedEntry = if (item.replacesEntryId == null) filled.toEntry(index, assistantId, day, latestDay, sentAt, library, onMissingEquivalent)
                else resolveEdit(filled, index, assistantId, day, latestDay, sentAt, library, history, usedTargets, targets.chosen, onMissingEquivalent)
            // AW-05: the photo's own text counts only for the one product it can be assigned to.
            val catalogFood = row
            var entry = resolvedEntry.first?.let { found ->
                if (found.basis == "web") found.copy(source_url = item.sourceUrl) else found
            }?.let {
                if (catalogFood == null) it else it.copy(basis = "catalog", catalog_version = catalogFood.version,
                    // LT-19, AW-13: the catalog's ingredients stay with the pending row.
                    ingredients = IngredientText.join(catalogFood.product.ingredients) ?: "")
            }?.let { row ->
                if (items.size != 1) row else row.copy(ingredients = IngredientText.join(row.ingredients, photoIngredients) ?: row.ingredients)
            }
            // LT-12a, PK-19: a food read from the cited page is saved, and shared, from the page's own values.
            if (entry != null && entry.basis == "web" && item.replacesEntryId == null) {
                webResult(history, item.sourceUrl)?.let { (card, found) ->
                    val scanned = scannedBarcode(history, card).takeIf { items.size == 1 }
                    PackagedSave.fromWeb(found, scanned)?.let { packaged += packagedSaveAction(entry.id, assistantId, it) }
                }
            }
            // LT-09, PK-19: the same Save to My Foods choice as a scan.
            if (entry != null && catalogFood != null && item.replacesEntryId == null) {
                val saved = catalogFood.asFood()
                if (saved.issues().isEmpty())
                    packaged += packagedSaveAction(entry.id, assistantId, PackagedSave(saved, emptyList(), labelReader = CATALOG_READER))
            }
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
                    fixed, hasLabelPhoto, estimated) + activeLabelProblems(label, photoProduct?.barcode?.value,
                    MyFoodMatcher.resolve(library, item.myFoodId)?.food, activeCaptures)).distinct().map { (field, reason) -> SkillIssue("invalid_label", "items[$index].$field", reason) }
                if (rejected.isNotEmpty()) {
                    issues += rejected
                    return@mapIndexed null to rejected.joinToString("; ") { it.readable() }
                }
                if (labelValues != null) entry = entry.withMissing(labelValues)
                if (item.replacesEntryId == null) {
                    // Never assign one turn's barcode to multiple items.
                    val barcode = photoProduct?.barcode?.value?.takeIf { items.size == 1 }
                    packaged += packagedSaveAction(entry.id, assistantId, PackagedSave.fromLabel(label, barcode, labelReader))
                }
            }
            entry to resolvedEntry.second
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

    /** LT-12a: the latest card in this chat whose result cited [url]. */
    private suspend fun webResult(history: List<ChatMessage>, url: String?): Pair<ChatMessage, WebFood>? {
        for (message in history.asReversed().filter { it.role == "assistant" }) {
            val found = dao.actionsForMessage(message.id).firstOrNull { it.type == WebSearch.ACTION }
                ?.let { runCatching { Json.decodeFromString<WebSearchCard>(it.payload).result }.getOrNull() }
                ?.let(WebSearch::found)
            if (found != null && found.sourceUrl == url) return message to found
        }
        return null
    }

    /** LT-12a: the barcode decoded from a photo in the message that led to the search [card], if any. */
    private fun scannedBarcode(history: List<ChatMessage>, card: ChatMessage): String? {
        val asked = history.subList(0, history.indexOf(card)).lastOrNull { it.isSentByMe() } ?: return null
        return Json.decodeFromString<JsonArray>(asked.api_content).firstNotNullOfOrNull {
            (it as? JsonObject)?.field("text")?.let(PhotoProductLookup::barcode)
        }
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
        item: EstimatedFood, index: Int, messageId: String, day: LocalDate, latestDay: LocalDate, sentAt: ZonedDateTime,
        library: List<FoodReference>, history: List<ChatMessage>, used: MutableSet<String>, attached: Set<String>,
        onMissingEquivalent: (ServingEquivalentOffer) -> Unit,
    ): Pair<FoodEntry?, String?> {
        val id = requireNotNull(item.replacesEntryId)
        val field = "items[$index].replaces_entry_id"
        if (!used.add(id)) return null to "$field: the same entry appears twice; send one corrected item per ID"
        val original = dao.entry(id)?.takeIf(FoodEntry::isLogged)
        val date = original?.date ?: item.foodDate?.toString() ?: day.toString()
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
        if (similar.size > 1 && !choseTarget && id !in attached && id !in userText && !uniquelyRecent &&
            !(original.meal_type in userText.lowercase() && similar.count { it.meal_type == original.meal_type } == 1) &&
            time.withSecond(0).withNano(0).toString() !in userText) {
            return null to "$field: ambiguous; ask which entry with ask_choice. Candidates: ${choices(similar)}"
        }
        val correctedDate = item.foodDate ?: LocalDate.parse(original.date)
        val keepTime = item.time == null && correctedDate.toString() == original.date
        val (row, error) = item.copy(foodDate = correctedDate, time = if (keepTime) null else item.time ?: time)
            .toEntry(index, messageId, day, latestDay, sentAt, library, onMissingEquivalent)
        if (row == null) return null to error
        val adjusted = row.copy(
            eaten_at = if (keepTime) original.eaten_at else row.eaten_at,
            eaten_at_offset = if (keepTime) original.eaten_at_offset else row.eaten_at_offset,
            brand = row.brand ?: original.brand, product_size = row.product_size ?: original.product_size,
            ingredients = row.ingredients ?: original.ingredients,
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
            DrinkLink(it.id, db.drinkDao().linked(it.id) != null, it.edit_snapshot != null, it.name)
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
    /** LK-102: a chat can go when nothing from it is more than a proposal. */
    suspend fun chatDeletable(chat: String): Boolean =
        dao.keptFoodInChat(chat) == 0 && db.drinkDao().keptInChat(chat) == 0

    /**
     * LK-102: delete a chat, its messages, actions and unsaved proposals in one transaction,
     * then its photos that no other message refers to. Returns false and changes nothing when
     * saved food or drinks came from it.
     */
    suspend fun deleteChat(chat: String): Boolean {
        val photoPaths = db.withTransaction {
            if (!chatDeletable(chat)) return@withTransaction null
            val paths = dao.chatPhotoPaths(chat).flatMap { raw ->
                runCatching { Json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
            }
            dao.deleteChatProposals(chat)
            db.drinkDao().deleteChatProposals(chat)
            dao.deleteChatActions(chat)
            dao.deleteChatMessages(chat)
            dao.deleteConversation(chat)
            paths
        } ?: return false
        photos.keepRetainedPhotos {
            photoPaths.distinct().filter { dao.photoReferences(it) == 0 }.forEach { photos.file(it).delete() }
        }
        return true
    }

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

    private suspend fun resultsFor(previous: ChatMessage?, choice: List<String>? = null): List<JsonObject> =
        replayHelper.resultsFor(previous, choice)

    private suspend fun resolvedProposalContext(history: List<ChatMessage>, immediate: String?): List<JsonObject> =
        replayHelper.resolvedProposalContext(history, immediate)

    private fun replay(history: List<ChatMessage>, retention: Int): List<JsonObjectMessage> =
        replayHelper.replay(history, retention)

    private fun imageBlock(file: File): JsonObject = replayHelper.imageBlock(file)

    /** SK-11, SK-25, SK-26: Claude picks saved foods by ID; problems go back to Claude, not to the chat. */
    private fun EstimatedFood.toEntry(
        index: Int, messageId: String, foodDay: LocalDate, latestDay: LocalDate, now: ZonedDateTime, library: List<FoodReference>,
        onMissingEquivalent: (ServingEquivalentOffer) -> Unit,
    ): Pair<FoodEntry?, String?> {
        val at = "items[$index]"
        val day = foodDate ?: foodDay
        if (day > latestDay) return null to "$at.food_date: after the local date the message was sent; ask the user which day"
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
            // LT-10: a saved food is My Foods and a pack reading is the label, whatever Claude said.
            basis = when {
                saved != null -> "my_food"
                label != null -> "label"
                else -> basis
            },
            ingredients = IngredientText.join(saved?.ingredients, label?.ingredients)
                // LT-19: a web result has no ingredient text, so it reads as not checked.
                ?: "".takeIf { label != null || saved?.isPackaged == true || basis == "web" },
        ) to null
    }
}

/** PK-06a: adds the label's nutrients that this entry has no value for. */
private fun FoodEntry.withMissing(label: Map<String, Double>): FoodEntry {
    val missing = label - foodItem().allValues().keys
    if (missing.isEmpty()) return this
    val extras = missing.filterKeys { NutrientCatalog[it]?.core == false }
    return copy(fiber_g = fiber_g ?: missing["fiber_g"],
        nutrients = if (extras.isEmpty()) nutrients
            else Json.encodeToString(Json.decodeFromString<Map<String, Double>>(nutrients) + extras))
}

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
