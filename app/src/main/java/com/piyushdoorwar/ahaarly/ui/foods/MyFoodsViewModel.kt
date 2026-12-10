package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.data.prefs.SavedFoodTurn
import com.piyushdoorwar.ahaarly.data.prefs.SavedFoodSession
import com.piyushdoorwar.ahaarly.data.prefs.FoodSessionStore
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.SkillLimits
import com.piyushdoorwar.ahaarly.core.chat.RouteReason
import com.piyushdoorwar.ahaarly.core.chat.ModelTier
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.data.images.CameraTarget
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.LabelBarcodeMatch
import com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftWorker
import com.piyushdoorwar.ahaarly.data.catalog.labelPhotoBarcodes
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.claude.claudeError
import com.piyushdoorwar.ahaarly.claude.claudeFailure
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.telemetry.ClaudeErrorReason
import com.piyushdoorwar.ahaarly.core.chat.ChatPayload
import com.piyushdoorwar.ahaarly.core.chat.ChoiceOption
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.LoggedFoodSeed
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.model.mentionsNutritionLabel
import com.piyushdoorwar.ahaarly.core.model.permitsLabelValues
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import com.piyushdoorwar.ahaarly.data.db.asMyFood
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.isSentByMe
import com.piyushdoorwar.ahaarly.data.db.editOriginal
import com.piyushdoorwar.ahaarly.data.db.matchesEditTarget
import com.piyushdoorwar.ahaarly.data.db.recordUsage
import com.piyushdoorwar.ahaarly.ui.day.ChatAction
import com.piyushdoorwar.ahaarly.ui.day.ChatDraft
import com.piyushdoorwar.ahaarly.ui.day.DraftActions
import java.io.File
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class FoodTurn(
    val sentAt: Long, val user: Boolean, val text: String, val blocks: JsonArray,
    val photos: List<File> = emptyList(),
    /** SK-07: a rejected draft and its error result; replayed to Claude, not shown. */
    val hidden: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
    val unanswered: Boolean = false,
    val replyFailure: String? = null,
    /** CL-12: diagnosable detail, in memory only (not in [SavedFoodTurn]). */
    val failureDetail: String? = null,
)

data class FoodSession(
    val id: String = UUID.randomUUID().toString(),
    val foodId: String? = null,
    val draft: ChatDraft = ChatDraft(),
    val turns: List<FoodTurn> = emptyList(),
    val food: MyFood = MyFood(),
    val hasProposal: Boolean = false,
    val labelPhotoRequested: Boolean = false,
    val action: ChatAction = ChatAction(),
    val loggedSeed: LoggedFoodSeed? = null,
    val rejectedScaledDraft: MyFood? = null,
    val catalogBarcode: String? = null,
    val catalogLabelPhoto: String? = null,
)

internal sealed interface CatalogDraftReview {
    data class Ready(val draft: CatalogDraftSubmission, val firstShare: Boolean) : CatalogDraftReview
    data class Blocked(val message: String, val retake: Boolean = true) : CatalogDraftReview
}

private const val SESSION_PHOTOS = 6

class MyFoodsViewModel(app: Application) : AndroidViewModel(app), DraftActions {
    private val container = (app as AhaarlyApp).container
    private val dao = container.database.dayDao()
    private val repository = MyFoodRepository(container.database)
    val foods = repository.foods
    private val _session = MutableStateFlow(FoodSession())
    val session = _session.asStateFlow()
    private var job: Job? = null
    private var preparingEntry = false
    private val sessionStore = FoodSessionStore(app.filesDir)
    private val sessionWrites = Dispatchers.IO.limitedParallelism(1)
    private val _pending = MutableStateFlow<SavedFoodSession?>(null)
    /** MF-Q11: an unfinished session from an earlier visit, offered as Resume or Discard. */
    val pending = _pending.asStateFlow()

    init {
        viewModelScope.launch(sessionWrites) {
            if (_session.value.turns.isEmpty()) _pending.value = sessionStore.load()
        }
    }

    fun resume() {
        val saved = _pending.value ?: return
        job?.cancel()
        val photos = container.photos
        _session.value = FoodSession(
            id = saved.id, foodId = saved.foodId, food = saved.food, hasProposal = saved.hasProposal,
            loggedSeed = saved.loggedSeed, rejectedScaledDraft = saved.rejectedScaledDraft,
            catalogBarcode = saved.catalogBarcode, catalogLabelPhoto = saved.catalogLabelPhoto,
            draft = ChatDraft(saved.draftText, saved.draftPhotos.map(photos::draftPhoto).filter(File::isFile)),
            turns = saved.turns.map { turn ->
                FoodTurn(turn.sentAt, turn.user, turn.text, Json.parseToJsonElement(turn.blocks) as JsonArray,
                    turn.photos.map(photos::draftPhoto).filter(File::isFile), turn.hidden,
                    turn.id ?: UUID.randomUUID().toString(), turn.unanswered, turn.replyFailure)
            },
        )
        _pending.value = null
    }

    fun discardPending() {
        val saved = _pending.value ?: return
        _pending.value = null
        saved.photoNames.map(container.photos::draftPhoto).forEach(File::delete)
        viewModelScope.launch(sessionWrites) { sessionStore.save(null) }
    }

    private fun persist(session: FoodSession) {
        val saved = SavedFoodSession(
            id = session.id, foodId = session.foodId, draftText = session.draft.text,
            draftPhotos = session.draft.photos.map(File::getName),
            turns = session.turns.map {
                SavedFoodTurn(it.sentAt, it.user, it.text, it.blocks.toString(), it.photos.map(File::getName), it.hidden,
                    it.id, it.unanswered, it.replyFailure)
            },
            food = session.food, hasProposal = session.hasProposal,
            loggedSeed = session.loggedSeed, rejectedScaledDraft = session.rejectedScaledDraft,
            catalogBarcode = session.catalogBarcode, catalogLabelPhoto = session.catalogLabelPhoto,
        )
        viewModelScope.launch(sessionWrites) {
            try {
                sessionStore.save(saved)
            } catch (_: Exception) {
                // The session stays in memory; the next change tries again.
            }
        }
    }

    fun start(food: FoodReference? = null, seed: MyFood? = null, labelPhoto: Boolean = false) {
        end()
        _session.value = FoodSession(
            foodId = food?.id, food = seed ?: food?.food ?: MyFood(),
            hasProposal = food != null || seed != null, labelPhotoRequested = labelPhoto,
            catalogBarcode = seed?.barcode?.takeIf { labelPhoto },
        )
    }

    internal fun startFromEntry(entryId: String, actionId: String?, onReady: () -> Unit, onError: () -> Unit) {
        if (preparingEntry) return
        preparingEntry = true
        viewModelScope.launch {
            var staged = emptyList<File>()
            try {
                val entry = dao.entry(entryId)?.takeIf { it.isLogged() || it.status == "proposed" } ?: return@launch onError()
                if (entry.status == "proposed" && (entry.proposal_message_id?.let { dao.message(it)?.proposal_resolution } != null ||
                    entry.editOriginal()?.let { !it.matchesEditTarget(dao.entry(it.id)) } == true)) return@launch onError()
                val source = sourceTurns(entry)
                staged = container.photos.stageRetained(source.flatMap(ChatMessage::imagePaths).distinct().takeLast(SESSION_PHOTOS))
                val volume = container.database.drinkDao().linked(entry.id)?.takeUnless { it.status == "pending_delete" }?.volumeMl
                val seed = entry.loggedFoodSeed(source.mapNotNull(ChatMessage::text), actionId, volume)
                val turn = FoodTurn(System.currentTimeMillis(), true, "", JsonArray(listOf(RequestPlan.text(seed.prompt()))),
                    staged, hidden = true, unanswered = true)
                val session = FoodSession(turns = listOf(turn), loggedSeed = seed)
                val saved = withContext(sessionWrites) { sessionStore.load() }
                if (saved != null || _session.value.turns.isNotEmpty()) return@launch onError()
                _session.value = session
                persist(session)
                staged = emptyList()
                onReady()
                sendTurn(turn.id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                onError()
            } finally {
                staged.forEach(File::delete)
                preparingEntry = false
            }
        }
    }

    private suspend fun sourceTurns(entry: FoodEntry): List<ChatMessage> {
        val proposal = entry.proposal_message_id?.let { dao.message(it) } ?: return emptyList()
        val earlier = dao.messages(proposal.chat_id).takeWhile { it.id != proposal.id }.filter(ChatMessage::isSentByMe)
        val name = folded(entry.name)
        return earlier.takeLast(12).filter { it == earlier.lastOrNull() ||
            (name.isNotBlank() && " $name " in " ${folded(it.text.orEmpty())} ") }.takeLast(6)
    }

    fun clearLabelPhotoRequest() = update { it.copy(labelPhotoRequested = false) }

    fun retakeLabelPhoto() = update { it.copy(labelPhotoRequested = true, catalogLabelPhoto = null) }

    internal fun reviewCatalogSubmission(food: MyFood, onReady: (CatalogDraftReview?) -> Unit) {
        val snapshot = _session.value
        viewModelScope.launch {
            val barcode = snapshot.catalogBarcode
            val photo = snapshot.catalogLabelPhoto?.let(container.photos::draftPhoto)
            val version = container.versionName
            if (barcode == null || photo == null || version == null) {
                onReady(null)
                return@launch
            }
            val review = try {
                val seen = labelPhotoBarcodes(getApplication(), photo)
                val match = LabelBarcodeMatch.check(barcode, seen)
                val settings = container.settings.values.first()
                when {
                    match == LabelBarcodeMatch.MISMATCH -> CatalogDraftReview.Blocked(
                        "The label photo shows a different barcode. Retake the photo or scan the pack again before sharing.",
                    )
                    !settings.shareCatalogProducts || settings.account == null -> null
                    else -> CatalogDraftSubmission.fromLabel(food, barcode, match, version)?.let {
                        CatalogDraftReview.Ready(it, firstShare = !settings.catalogSharingNoticeSeen)
                    } ?: CatalogDraftReview.Blocked(
                        "Check the label values and enter a weight or volume to share this product.", retake = false,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                CatalogDraftReview.Blocked("The barcode in the label photo couldn't be checked. Retake the photo to share it.")
            }
            if (_session.value.id == snapshot.id) onReady(review)
        }
    }

    fun end() {
        job?.cancel()
        val previous = _session.value
        (previous.draft.photos + previous.turns.flatMap(FoodTurn::photos)).forEach(File::delete)
        _session.value = FoodSession()
        viewModelScope.launch(sessionWrites) { sessionStore.save(null) }
    }

    // MF-Q11: leaving the screen or the app keeps the session; only Save or Discard ends it.
    override fun onCleared() { job?.cancel() }

    internal fun store(
        food: MyFood, id: String?, onSaved: () -> Unit, onError: () -> Unit, sourceAction: String? = null,
        catalogDraft: CatalogDraftSubmission? = null,
    ) {
        val hadAiTurns = _session.value.turns.isNotEmpty()
        viewModelScope.launch {
            try {
                container.database.withTransaction {
                    if (sourceAction != null) {
                        val state = dao.action(sourceAction)?.state
                        check(state in setOf("ready", "offered"))
                        check(dao.transitionAction(sourceAction, requireNotNull(state), "confirmed") == 1)
                    }
                    repository.save(food, id)
                }
                val mode = when {
                    hadAiTurns -> "ai_chat"
                    !food.barcode.isNullOrBlank() -> "barcode"
                    else -> "manual_edit"
                }
                container.telemetry.recordFeature("my_food_saved", "my_foods", detail = mode)
                if (catalogDraft != null) queueCatalogDraft(catalogDraft)
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onError()
            }
        }
    }

    private suspend fun queueCatalogDraft(draft: CatalogDraftSubmission) {
        try {
            val settings = container.settings.values.first()
            val owner = settings.account?.id
            if (settings.shareCatalogProducts && owner != null) {
                CatalogDraftWorker.enqueue(getApplication(), owner, draft)
                if (!settings.catalogSharingNoticeSeen) container.settings.markCatalogSharingNoticeSeen()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            android.widget.Toast.makeText(getApplication(), "Food saved. Sharing couldn't be queued.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun removeFood(id: String, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                repository.delete(id)
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { onComplete(false) }
        }
    }

    override fun type(text: String) = update { it.copy(draft = it.draft.copy(text = text)) }

    override fun appendDictation(draftId: String, transcript: String) {
        if (_session.value.id != draftId) return
        update { state -> state.copy(draft = state.draft.copy(text = listOf(state.draft.text, transcript)
            .filter(String::isNotBlank).joinToString(" "))) }
    }

    override fun removePhoto(file: File) {
        update { it.copy(draft = it.draft.copy(photos = it.draft.photos - file)) }
        file.delete()
    }

    override fun prepareCamera(): CameraTarget? = try {
        container.photos.cameraTarget()
    } catch (_: Exception) {
        showError("Couldn't open a file for the camera.")
        null
    }

    override fun deleteCameraTarget(uri: Uri) = container.photos.deleteCameraTarget(uri)

    override fun showError(message: String) = update { it.copy(action = ChatAction(error = message)) }

    override fun attach(draftId: String, uris: List<Uri>, camera: Boolean) {
        val current = _session.value
        if (current.id != draftId || current.action.busy) {
            if (camera) uris.forEach(::deleteCameraTarget)
            return
        }
        work {
            try {
                // Spec 13: a My Foods session holds at most 6 photos.
                val inSession = current.draft.photos.size + current.turns.sumOf { it.photos.size }
                val slots = minOf(PhotoPolicy.MAX_ATTACHMENTS - current.draft.photos.size, SESSION_PHOTOS - inSession)
                if (slots <= 0) {
                    showError("A food session holds up to $SESSION_PHOTOS photos. Remove one first.")
                    return@work
                }
                for (uri in uris.take(slots)) {
                    val file = container.photos.stage(uri)
                    if (_session.value.id == draftId) update { it.copy(draft = it.draft.copy(photos = it.draft.photos + file)) }
                    else file.delete()
                }
            } finally {
                if (camera) uris.forEach(::deleteCameraTarget)
            }
        }
    }

    override fun send() = sendTurn(null)

    fun retryReply(id: String) = sendTurn(id)

    fun answerChoice(toolId: String, values: List<String>) {
        val last = _session.value.turns.lastOrNull()?.takeUnless { it.user || it.hidden } ?: return
        val asked = ChoiceQuestion.fromBlocks(last.blocks)?.takeIf { it.toolId == toolId } ?: return
        val picked = asked.question.options.filter { it.value in values }
        if (picked.isEmpty() || picked.size != values.size || (!asked.question.multi && picked.size != 1)) return
        sendTurn(id = null, picked = picked)
    }

    fun discardReply(id: String) {
        val state = _session.value
        if (state.action.busy) return
        val turn = state.turns.firstOrNull { it.id == id && it.unanswered } ?: return
        update { it.copy(turns = it.turns - turn) }
        turn.photos.forEach(File::delete)
    }

    private fun failReply(id: String, reason: String, detail: String? = null) {
        update { state -> state.copy(turns = state.turns.map { turn ->
            if (turn.id == id) turn.copy(replyFailure = reason, failureDetail = detail) else turn
        }, action = ChatAction()) }
    }

    private fun sendTurn(id: String?, picked: List<ChoiceOption>? = null) {
        val before = _session.value
        val retry = id?.let { before.turns.firstOrNull { turn -> turn.id == id && turn.unanswered } ?: return }
        val original = picked?.let { ChatDraft(text = it.joinToString(", ", transform = ChoiceOption::label)) } ?: before.draft
        if (retry == null && original.text.isBlank() && original.photos.isEmpty()) return
        work(sending = true) {
            val key = container.keys.useSaved()
            if (key == null) {
                if (retry != null) failReply(retry.id, ReplyFailure.MISSING_KEY)
                else update { it.copy(action = ChatAction(needsKey = true, error = "Add an Anthropic API key to chat.")) }
                return@work
            }
            val completed = before.turns.filterNot(FoodTurn::unanswered)
            val prefix = completed.lastOrNull()?.takeUnless(FoodTurn::user)?.blocks.orEmpty()
                .map { it.jsonObject }.filter { it["type"]?.jsonPrimitive?.contentOrNull == "tool_use" }
                .map { tool ->
                    val toolId = tool.getValue("id").jsonPrimitive.content
                    if (tool["name"]?.jsonPrimitive?.contentOrNull == ChoiceQuestion.TOOL) {
                        ChoiceQuestion.toolResult(toolId, picked?.map(ChoiceOption::value))
                    } else buildJsonObject {
                        put("type", "tool_result")
                        put("tool_use_id", toolId)
                        put("content", "The draft was displayed for review.")
                    }
                }
            val input = retry?.blocks ?: JsonArray(RequestPlan.textBlocks(
                before.loggedSeed?.prompt(includeSource = false).orEmpty(),
                if (before.hasProposal) "Current editable draft:\n${Json.encodeToString(before.food.copy(barcode = null))}" else "",
                if (before.catalogBarcode != null) {
                    "Use only values legible on the photographed product label. " +
                        "Prefer nutrition per 100 g or 100 ml. Ask for missing label values instead of estimating them."
                } else "",
                original.text.trim(),
            ))
            val requestBlocks = RequestPlan.withToolResults(input, prefix)
            val turn = retry?.copy(blocks = requestBlocks)
                ?: FoodTurn(System.currentTimeMillis(), true, original.text.trim(), requestBlocks, original.photos, unanswered = true)
            update { state ->
                val action = state.action.copy(turnId = turn.id)
                if (retry == null) state.copy(turns = state.turns + turn, draft = if (picked == null) ChatDraft() else state.draft, action = action)
                else state.copy(action = action)
            }
            // MR-03: a turn that adds photos goes to the deep tier.
            var route = ModelRouting.chat(container.settings.values.first().models, newPhotos = turn.photos.isNotEmpty())
            // SK-04, SK-05, SK-07a: a rejected draft goes back to Claude with the reasons.
            var failures = 0
            var stopSent = false
            val requested = (completed + turn).toMutableList()
            while (true) {
                val first = requested.indices.reversed().asSequence().filter { requested[it].user && !requested[it].hidden }
                    .drop(12).firstOrNull() ?: 0
                // Spec 13: photos from turns outside the window stay with the session's first request turn.
                val earlierPhotos = requested.take(first).flatMap(FoodTurn::photos)
                val plan = withContext(Dispatchers.IO) {
                    requested.drop(first).mapIndexed { i, turn -> toRequest(i, turn, if (i == 0) earlierPhotos else emptyList()) }
                }
                val reply = try {
                    val partial = StringBuilder()
                    container.claude.foodReply(key, route, plan, onComplete = dao.recordUsage("my_food", route)) { chunk ->
                        val text = partial.append(chunk).toString()
                        update { state -> if (state.id == before.id) state.copy(action = state.action.copy(replyText = text)) else state }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val failure = claudeFailure(e)
                    container.telemetry.recordClaudeError("my_foods", e, failure)
                    failReply(turn.id, failure.reason, claudeError(e).takeIf { ReplyFailure.showsDetail(failure.reason) })
                    return@work
                }
                if (reply.stopReason !in setOf("end_turn", "tool_use")) {
                    failReply(turn.id, ReplyFailure.fromStop(reply.stopReason))
                    return@work
                }
                val blocks = reply.blocks.map { it.jsonObject }
                val calls = if (reply.stopReason == "tool_use") blocks.filter { it["type"]?.jsonPrimitive?.contentOrNull == "tool_use" } else emptyList()
                val text = blocks.filter { it["type"]?.jsonPrimitive?.contentOrNull == "text" }
                    .mapNotNull { it["text"]?.jsonPrimitive?.contentOrNull }.joinToString("\n\n")
                val parsed = runCatching { ChatPayload.editorReply(calls)?.also { draft ->
                    val seed = before.loggedSeed ?: return@also
                    val errors = seed.problems(draft)
                    require(errors.isEmpty()) { errors.joinToString("; ") }
                    val differences = seed.differences(draft)
                    val hasLabelEvidence = seed.sourceText.any(::mentionsNutritionLabel) || requested.any {
                        it.photos.any(File::isFile) || it.user && mentionsNutritionLabel(it.text)
                    }
                    if (differences.isNotEmpty() && !permitsLabelValues(draft, _session.value.rejectedScaledDraft, differences, text, hasLabelEvidence)) {
                        update { it.copy(rejectedScaledDraft = draft) }
                        val equivalent = draft.equivalent_amount?.let { " (${displayAmount(it, draft.equivalent_unit)} ${draft.equivalent_unit})" }.orEmpty()
                        throw IllegalArgumentException(differences.entries.joinToString("; ") { (key, expected) ->
                            val unit = NutrientCatalog[key]?.unit?.symbol
                            "$key: expected ${displayAmount(expected, unit)} for ${draft.serving}$equivalent from " +
                                "${displayAmount(seed.eaten.nutrients.getValue(key), unit)} $unit per ${seed.eaten.serving}"
                        } + "; If the label is clearer, repeat the draft and name the changed nutrients and the evidence in the reply.")
                    }
                } }
                val problem = parsed.exceptionOrNull()
                if (problem != null) {
                    if (problem !is IllegalArgumentException) throw problem
                    failures++
                    if (stopSent) {
                        failReply(turn.id, ReplyFailure.CORRECTION_LIMIT)
                        return@work
                    }
                    if (failures > SkillLimits.MAX_CORRECTIONS && route.tier == ModelTier.FAST) {
                        route = ModelRouting.chat(container.settings.values.first().models, newPhotos = false, escalation = true)
                    }
                    val allowed = SkillLimits.MAX_CORRECTIONS + if (route.reason == RouteReason.ESCALATION) 1 else 0
                    stopSent = failures > allowed
                    val result = JsonArray(calls.map { call ->
                        buildJsonObject {
                            put("type", "tool_result")
                            put("tool_use_id", call.getValue("id").jsonPrimitive.content)
                            put("content", SkillLimits.errorResult(problem.message.orEmpty().split("; "), stop = stopSent))
                            put("is_error", true)
                        }
                    })
                    val now = System.currentTimeMillis()
                    requested += FoodTurn(now, false, "", reply.blocks, hidden = true)
                    requested += FoodTurn(now, true, "", result, hidden = true)
                    update { state -> state.copy(action = state.action.copy(replyText = "", status = "Checking the details…")) }
                    continue
                }
                val proposed = parsed.getOrThrow()
                update { state -> state.copy(
                    food = proposed?.copy(barcode = state.food.barcode) ?: state.food, hasProposal = state.hasProposal || proposed != null,
                    catalogLabelPhoto = if (proposed != null && state.catalogBarcode != null && turn.photos.isNotEmpty()) {
                        turn.photos.singleOrNull()?.name
                    } else state.catalogLabelPhoto,
                    rejectedScaledDraft = if (proposed == null) state.rejectedScaledDraft else null,
                    turns = state.turns.filterNot { it.id == turn.id } +
                        turn.copy(unanswered = false, replyFailure = null, failureDetail = null) + requested.drop(completed.size + 1) +
                        FoodTurn(System.currentTimeMillis(), false, text, reply.blocks),
                    action = ChatAction(),
                ) }
                break
            }
        }
    }

    private fun toRequest(index: Int, turn: FoodTurn, earlier: List<File> = emptyList()): JsonObjectMessage {
        val blocks = if (index == 0 && turn.user) {
            turn.blocks.filter { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull != "tool_result" }
        } else turn.blocks
        val images = (earlier + turn.photos).map { file -> buildJsonObject {
            put("type", "image")
            put("source", buildJsonObject {
                put("type", "base64")
                put("media_type", "image/jpeg")
                put("data", Base64.getEncoder().encodeToString(file.readBytes()))
            })
        } }
        return JsonObjectMessage(buildJsonObject {
            put("role", if (turn.user) "user" else "assistant")
            put("content", JsonArray(blocks + images))
        }.toString())
    }

    private fun work(sending: Boolean = false, block: suspend () -> Unit) {
        if (_session.value.action.busy) return
        val id = _session.value.id
        update { it.copy(action = ChatAction(busy = true, sending = sending)) }
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_session.value.id == id) {
                    val turnId = _session.value.action.turnId
                    if (turnId == null) showError("Couldn't complete that request. Try again.")
                    else failReply(turnId, ClaudeErrorReason.OTHER, claudeError(e))
                }
            } finally {
                if (_session.value.id == id && _session.value.action.busy) update { it.copy(action = ChatAction()) }
            }
        }
    }

    private fun update(transform: (FoodSession) -> FoodSession) {
        val before = _session.value
        _session.update(transform)
        val after = _session.value
        // MF-Q11: save only when the conversation, draft or food changed, not on every streamed chunk.
        if (after.turns != before.turns || after.draft != before.draft || after.food != before.food ||
            after.hasProposal != before.hasProposal || after.id != before.id || after.rejectedScaledDraft != before.rejectedScaledDraft) persist(after)
    }
}

internal fun FoodEntry.loggedFoodSeed(sourceText: List<String>, actionId: String? = null, volume: Double? = null): LoggedFoodSeed {
    val eaten = asMyFood()
    val portion = when {
        ServingMeasure.entries.any(eaten::supportsEquivalent) -> eaten.copy(equivalent_amount = quantity, equivalent_unit = unit)
        volume != null -> eaten.copy(equivalent_amount = volume, equivalent_unit = "mL")
        else -> eaten
    }
    return LoggedFoodSeed(portion, sourceText, actionId)
}

private fun LoggedFoodSeed.prompt(includeSource: Boolean = true): String = buildString {
    append("Logged food and eaten portion (app context):\n").append(Json.encodeToString(eaten))
    if (includeSource && sourceText.isNotEmpty()) sourceText.joinTo(this, "\n", "\nText from its original conversation:\n") { it.take(1500) }
}
