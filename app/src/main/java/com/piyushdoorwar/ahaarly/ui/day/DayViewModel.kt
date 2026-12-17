package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.RecordIds
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.data.auth.sendReplyReport
import com.piyushdoorwar.ahaarly.data.images.CameraTarget
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.data.db.editOriginal
import com.piyushdoorwar.ahaarly.claude.claudeError
import com.piyushdoorwar.ahaarly.claude.claudeFailure
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.telemetry.ClaudeErrorReason
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.data.db.isReportableAiReply
import com.piyushdoorwar.ahaarly.data.db.isCopiedReply
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.PlanMealLink
import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import com.piyushdoorwar.ahaarly.data.db.packagedSaveId
import com.piyushdoorwar.ahaarly.data.db.packagedShare
import com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftWorker
import com.piyushdoorwar.ahaarly.data.catalog.catalogDraftExpired
import com.piyushdoorwar.ahaarly.core.barcode.CatalogShareDecision
import com.piyushdoorwar.ahaarly.core.barcode.catalogShareDecision
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.piyushdoorwar.ahaarly.data.db.ChatActions
import com.piyushdoorwar.ahaarly.data.db.PersonalLearningResult
import com.piyushdoorwar.ahaarly.data.db.confirmPersonalLearning
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import com.piyushdoorwar.ahaarly.data.db.copyText
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.StaleProposalEdit
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import androidx.health.connect.client.records.NutritionRecord
import com.piyushdoorwar.ahaarly.data.prefs.DraftStore
import com.piyushdoorwar.ahaarly.data.prefs.FoodSessionStore
import com.piyushdoorwar.ahaarly.data.prefs.SavedDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class ChatSelection(val id: String, val daily: LocalDate? = null, val jump: String? = null) {
    companion object {
        fun today(day: LocalDate) = ChatSelection("day:$day", day)
    }
}

data class DayContent(
    val chatId: String,
    val messages: List<ChatMessage> = emptyList(),
    val entries: List<FoodEntry> = emptyList(),
    val actions: List<ChatActionRow> = emptyList(),
    val drinks: List<DrinkEntry> = emptyList(),
)

data class OtherNutrition(val id: String, val name: String, val source: String, val time: ZonedDateTime, val kcal: Double?)

/** HC-19: a record Ahaarly wrote that has no local entry; [entry] recreates it when it can be matched again. */
data class OrphanRecord(val recordId: String, val name: String, val time: ZonedDateTime, val kcal: Double?, val entry: FoodEntry?)

private data class ChoiceAnswer(val text: String, val values: List<String>)

data class ChatDraft(val text: String = "", val photos: List<File> = emptyList(), val dictated: Boolean = false,
    val remainingPhotos: List<File> = emptyList(), val referenceText: String = "") {
    val allPhotos: List<File> get() = photos + remainingPhotos

    // RSI-06: keep the selected evidence isolated, never discard the other staged photos.
    internal fun selectEvidence(indices: List<Int>): ChatDraft {
        require(indices.isNotEmpty() && indices.distinct().size == indices.size && indices.all { it in photos.indices })
        return copy(text = "", dictated = false,
            photos = photos.filterIndexed { index, _ -> index in indices },
            remainingPhotos = photos.filterIndexed { index, _ -> index !in indices } + remainingPhotos,
            referenceText = listOf(referenceText, text).filter(String::isNotBlank).distinct().joinToString("\n"))
    }

    internal fun restoreEvidence(): ChatDraft = copy(text = "", dictated = false, photos = allPhotos, remainingPhotos = emptyList(),
        referenceText = listOf(referenceText, text).filter(String::isNotBlank).distinct().joinToString("\n"))

    // Subsequent products need their own text/portion; never replay the first product's message.
    internal fun afterCommitted(): ChatDraft? = remainingPhotos.takeIf { it.isNotEmpty() }?.let { ChatDraft(photos = it, referenceText = referenceText) }
}

data class ChatAction(
    val busy: Boolean = false,
    val sending: Boolean = false,
    val error: String? = null,
    val replyText: String = "",
    val status: String? = null,
    val turnId: String? = null,
    val stoppedPartial: String? = null,
    val pendingSend: PendingSend? = null,
    val labelHint: String? = null,
    val planActionId: String? = null,
    val planMealIndex: Int? = null,
    val planGenerationChatId: String? = null,
    val preferenceActionId: String? = null,
    val preferenceDismissing: Boolean = false,
) {
    val canStopReply: Boolean get() = busy && sending && turnId != null && stoppedPartial == null
    internal val savingLocally: Boolean get() = busy && status == "Saving on this device…"
    internal fun stoppingReply(): ChatAction = copy(stoppedPartial = replyText, status = "Stopping reply…")
}

interface DraftActions {
    fun type(text: String)
    fun appendDictation(draftId: String, transcript: String)
    fun removePhoto(file: File)
    fun prepareCamera(): CameraTarget?
    fun deleteCameraTarget(uri: Uri)
    fun showError(message: String)
    fun attach(draftId: String, uris: List<Uri>, camera: Boolean = false)
    fun send()
    fun stopReply()
}

@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModel(app: Application) : AndroidViewModel(app), DraftActions {
    private val container = (app as AhaarlyApp).container
    private val dao = container.database.dayDao()
    val photos = container.photos
    internal val reportAppVersion get() = container.versionName ?: "unknown"

    /** RP-03/04: only explicit submit; mark locally after a successful server receipt. */
    internal suspend fun submitReport(messageId: String, payload: com.piyushdoorwar.ahaarly.core.chat.ReplyReportPayload): String? {
        return try {
            val message = dao.message(messageId) ?: return "This reply is no longer available."
            if (!message.isReportableAiReply() || message.chat_id != _selected.value.id) return "This reply is no longer available."
            container.sendReplyReport(payload)?.let { return it }
            dao.insertAction(com.piyushdoorwar.ahaarly.data.db.ChatActionRow(
                "reported:$messageId", messageId, REPORT_MARKER, "{}", "confirmed"))
            null
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { "Couldn't save this report's status. Try again." }
    }
    private val _today = MutableStateFlow(actualToday())
    val today = _today.asStateFlow()
    private val _selected = MutableStateFlow(ChatSelection.today(_today.value))
    val selected = _selected.asStateFlow()
    val conversations = dao.conversations().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val foodRepository = MyFoodRepository(container.database)
    private val targetedEdits = com.piyushdoorwar.ahaarly.data.db.TargetedFoodEditRecovery(
        foodRepository, FoodSessionStore(app.filesDir)) { container.settings.values.first().account?.id }
    private val chatActions = ChatActions(dao)
    val foods = foodRepository.foods
    val barcodeNudgeDismissals = container.settings.values.map { it.dismissedBarcodeNudges }
    internal val savePackagedFoods = container.settings.values.map { it.savePackagedFoods }
    internal val catalogSharePolicy = container.settings.values.map { it.shareCatalogProducts to it.catalogSharingNoticeSeen }
    private val shareMutex = Mutex()
    internal fun dismissBarcodeNudge(key: String) {
        viewModelScope.launch { try { container.settings.dismissBarcodeNudge(key) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { showError("Couldn't remember this choice. Try again.") } }
    }
    private val _drafts = MutableStateFlow<Map<String, ChatDraft>>(emptyMap())
    val drafts = _drafts.asStateFlow()
    private val draftStore = DraftStore(app.filesDir)
    private val draftWrites = Dispatchers.IO.limitedParallelism(1)

    init {
        // DC-17: bring back unsent drafts, then drop staged photos no draft refers to.
        viewModelScope.launch(draftWrites) {
            val saved = draftStore.load().mapValues { (_, draft) ->
                ChatDraft(draft.text, draft.photos.map(photos::draftPhoto).filter(File::isFile), draft.dictated,
                    draft.remainingPhotos.map(photos::draftPhoto).filter(File::isFile), draft.referenceText)
            }
            _drafts.value = saved + _drafts.value
            // The My Foods session (MF-Q11) shares the staging folder; keep its photos too.
            val session = FoodSessionStore(app.filesDir).load()?.photoNames.orEmpty()
            photos.pruneDraftPhotos(_drafts.value.values.flatMap { it.allPhotos }.map(File::getName).toSet() + session)
        }
    }

    private fun setDrafts(value: Map<String, ChatDraft>) {
        _drafts.value = value
        val snapshot = value.mapValues { (_, draft) -> SavedDraft(draft.text, draft.photos.map(File::getName), draft.dictated, draft.remainingPhotos.map(File::getName), draft.referenceText) }
        viewModelScope.launch(draftWrites) {
            try {
                draftStore.save(snapshot)
            } catch (_: Exception) {
                // The draft stays in memory; the next change tries to save again.
            }
        }
    }
    internal data class LabelEditorState(val chatId: String, val draft: ChatDraft,
        val evidence: com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead,
        val fields: com.piyushdoorwar.ahaarly.core.chat.LocalLabelEntry.Editor, val id: String)

    private val _labelEditor = MutableStateFlow<LabelEditorState?>(null)
    internal val labelEditor = _labelEditor.asStateFlow()

    internal fun dismissLabelEditor() { _labelEditor.value = null }

    internal data class ProductPhotoSelection(val chatId: String, val draft: ChatDraft, val choices: List<List<Int>>)
    private val _productPhotoSelection = MutableStateFlow<ProductPhotoSelection?>(null)
    internal val productPhotoSelection = _productPhotoSelection.asStateFlow()

    internal fun dismissProductPhotoSelection() { _productPhotoSelection.value = null }

    /** User explicitly chooses which evidence stays in the composer. Never sends or saves. */
    internal fun selectProductPhotos(selection: ProductPhotoSelection, indices: List<Int>) {
        if (_action.value.busy || _productPhotoSelection.value != selection) return
        val chatId = _selected.value.id
        if (chatId != selection.chatId || _drafts.value[chatId] != selection.draft ||
            indices !in selection.choices || indices.isEmpty()) {
            dismissProductPhotoSelection()
            return
        }
        setDrafts(_drafts.value + (chatId to selection.draft.selectEvidence(indices)))
        dismissProductPhotoSelection()
        _action.value = ChatAction(labelHint = "Selected product ready. Enter only this product’s amount or details. Other photos and original text are kept separately.")
    }

    internal fun restoreRemainingPhotos(chatId: String, expected: ChatDraft) {
        if (_action.value.busy || _selected.value.id != chatId || _drafts.value[chatId] != expected ||
            expected.remainingPhotos.isEmpty()) return
        dismissProductPhotoSelection()
        dismissLabelEditor()
        setDrafts(_drafts.value + (chatId to expected.restoreEvidence()))
        _action.value = ChatAction(labelHint = "Photos restored. Choose one product before sending if the evidence is ambiguous.")
    }

    private fun consumeComposerDraft(chatId: String, expected: ChatDraft) {
        // Called only after durable local turn/review creation, not on a failed preflight.
        if (_drafts.value[chatId] != expected) return
        val remainder = expected.afterCommitted()
        setDrafts(if (remainder == null) _drafts.value - chatId else _drafts.value + (chatId to remainder))
    }

    internal fun reviewLabelEditor(editor: LabelEditorState, name: String, amount: String) {
        if (_action.value.busy || _labelEditor.value != editor) return
        val chat = _selected.value
        if (chat.id != editor.chatId || _drafts.value[chat.id] != editor.draft) {
            dismissLabelEditor()
            return
        }
        runAction(status = "Preparing label review…") {
            val settings = container.settings.values.first()
            if (container.chat.reviewLocalLabel(chat.id, chat.daily, name, amount, editor.draft.photos,
                    editor.evidence, settings, ZonedDateTime.now(), editor.id)) {
                dismissLabelEditor()
                consumeComposerDraft(chat.id, editor.draft)
            } else {
                _action.value = ChatAction(error = "Couldn't prepare this label. Check the amount or use the existing saved food.")
            }
        }
    }

    private val _action = MutableStateFlow(ChatAction())
    val action = _action.asStateFlow()
    private var actionJob: Job? = null
    /** CL-12: diagnosable detail for failed turns, kept in memory only. */
    private val _failureDetails = MutableStateFlow<Map<String, String>>(emptyMap())
    val failureDetails = _failureDetails.asStateFlow()
    private var foreground = false
    private var visibleDay: LocalDate? = null
    private var readJob: Job? = null
    private val _otherNutrition = MutableStateFlow<List<OtherNutrition>>(emptyList())
    val otherNutrition = _otherNutrition.asStateFlow()
    private val _logIssues = MutableStateFlow<Map<String, String>>(emptyMap())
    val logIssues = _logIssues.asStateFlow()
    private val _orphans = MutableStateFlow<List<OrphanRecord>>(emptyList())
    val orphans = _orphans.asStateFlow()
    /** HC-20: every entry, on any day, that is not in Health Connect. */
    val unsynced = dao.observeUnsynced().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var cleanupDay: LocalDate? = null
    private var cleanupSetting: Int? = null

    internal val mealPlans = combine(dao.observeMealPlanActions(), dao.observeMealPlanEntries()) { actions, entries ->
        MealPlanProjection(actions, entries)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    internal val mealSuggestionSettings = container.settings.values.map {
        it.mealPlanSuggestion to it.mealPlanDismissedDay
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val content = _selected.flatMapLatest { chat ->
        combine(dao.observeMessages(chat.id), dao.observeChatEntries(chat.id), dao.observeActions(chat.id),
            container.database.drinkDao().observeChat(chat.id)) { messages, entries, actions, drinks ->
            DayContent(chat.id, messages, entries, actions, drinks)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DayContent(_selected.value.id))

    fun linkedDrinks(day: LocalDate) = container.database.drinkDao().observeLinkedOn(day.toString())
    fun linkedDrink(entryId: String) = container.database.drinkDao().observeLinked(entryId)

    fun editTargets(ids: List<String>) = dao.observeEditTargets(ids)
    fun editDrinks(ids: List<String>) = container.database.drinkDao().observeLinkedForEdits(ids)
    suspend fun markChangedProposals(ids: Set<String>) = container.chat.markChangedProposals(ids)

    fun log(day: LocalDate) = dao.observeEntries(day.toString())
    fun starterHistory(day: LocalDate) = dao.observeStarterHistory(day.minusDays(29).toString(), day.toString())

    internal fun fillStarter(chatId: String, text: String): Boolean {
        if (_action.value.busy || _selected.value.id != chatId || _selected.value.daily == null) return false
        val draft = _drafts.value[chatId] ?: ChatDraft()
        if (draft.text.isNotBlank() || draft.allPhotos.isNotEmpty()) return false
        type(text)
        return true
    }
    fun logOrigins(day: LocalDate) = dao.observeLogOrigins(day.toString())
    fun search(query: String) = dao.searchMessages(query)
    fun openChat(id: String, jump: String? = null) {
        if (_action.value.busy) return
        // Spec 14: a reopened default chat stays tied to its day.
        val daily = id.takeIf { it.startsWith("day:") }?.let { runCatching { LocalDate.parse(it.removePrefix("day:")) }.getOrNull() }
        _selected.value = ChatSelection(id, daily, jump)
        _action.value = ChatAction()
        viewModelScope.launch { dao.touchConversation(id, System.currentTimeMillis()) }
    }

    fun clearJump() { _selected.value = _selected.value.copy(jump = null) }

    fun newChat() {
        if (_action.value.busy) return
        _selected.value = ChatSelection(RecordIds.new())
        _action.value = ChatAction()
    }

    fun openToday() {
        if (_action.value.busy) return
        _selected.value = ChatSelection.today(actualToday())
        _action.value = ChatAction()
    }

    fun resetAfterRestore() {
        _drafts.value.values.flatMap(ChatDraft::allPhotos).forEach(File::delete)
        setDrafts(emptyMap())
        openToday()
    }

    /** Spec 14: the Rename dialog's sparkle. Reports a title or an error message. */
    fun suggestTitle(id: String, onResult: (title: String?, error: String?) -> Unit) {
        viewModelScope.launch {
            try {
                val session = container.sessions.useSaved() ?: return@launch onResult(null, "Sign in again to suggest a title.")
                val title = container.chat.suggestTitle(id, session, container.settings.values.first())
                onResult(title, if (title == null) "Couldn't suggest a title for this chat." else null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult(null, ReplyFailure.message(claudeFailure(e).reason))
            }
        }
    }

    fun rename(id: String, name: String, onComplete: (String?) -> Unit) {
        viewModelScope.launch {
            onComplete(persistChatTitle(name) { title -> dao.rename(id, title) })
        }
    }

    fun refreshDate(active: Boolean = foreground) {
        foreground = active
        if (!active) return
        val actual = actualToday()
        _today.value = actual
        viewModelScope.launch {
            val days = container.settings.values.first().photoDays
            if (actual != cleanupDay || days != cleanupSetting) {
                photos.prune(actual, days)
                cleanupDay = actual
                cleanupSetting = days
            }
        }
    }

    fun showDay(date: LocalDate) {
        visibleDay = date
        if (_logRetry.value?.pending != true) _logRetry.value = null
        _otherNutrition.value = emptyList()
        _logIssues.value = emptyMap()
        _orphans.value = emptyList()
        refreshOtherNutrition(date)
    }

    fun hideDay(date: LocalDate) {
        if (visibleDay != date) return
        visibleDay = null
        readJob?.cancel()
        _otherNutrition.value = emptyList()
        _logIssues.value = emptyMap()
        _orphans.value = emptyList()
    }

    private fun refreshOtherNutrition(date: LocalDate) {
        if (visibleDay != date) return
        readJob?.cancel()
        val zone = ZoneId.systemDefault()
        readJob = viewModelScope.launch {
            val health = container.health
            try {
                val granted = health.grantedPermissions()
                if (health.readPermission !in granted) return@launch
                val limit = com.piyushdoorwar.ahaarly.core.lookup.Lookups.legacyHistoryLimit(granted, actualToday())
                if (limit != null && date < limit) return@launch
                val start = DayBoundary.startOf(date, zone).toInstant()
                val end = DayBoundary.endExclusive(date, zone).toInstant()
                val records = health.readRange(start, end)
                val own = records.filter { it.metadata.dataOrigin.packageName == health.ownPackageName }
                    .associateBy { it.metadata.clientRecordId }
                val dayEntries = dao.entries(date.toString())
                val local = dayEntries.filter { it.status == "synced" }
                val known = dayEntries.map(FoodEntry::id).toSet()
                if (visibleDay != date) return@launch
                // HC-19: Ahaarly's own records with no local entry, such as after restoring an older backup.
                val orphanRecords = records.filter {
                    it.metadata.dataOrigin.packageName == health.ownPackageName && it.metadata.clientRecordId !in known &&
                        it.startTime >= start && it.startTime < end &&
                        (it.metadata.clientRecordId?.let { id -> dao.entry(id) == null } != false)
                }.sortedBy { it.startTime }.map { record -> orphan(record, date, zone) }
                if (visibleDay != date) return@launch
                _orphans.value = orphanRecords
                _logIssues.value = local.mapNotNull { entry ->
                    val stored = own[entry.id]
                    when {
                        stored == null -> entry.id to "Missing from Health Connect"
                        !NutritionRecordMapper.coreMatches(entry.foodItem(), stored) -> entry.id to "Changed in Health Connect"
                        else -> null
                    }
                }.toMap()
                _otherNutrition.value = records.asSequence()
                    .filter { it.metadata.dataOrigin.packageName != health.ownPackageName }
                    .filter { it.startTime >= start && it.startTime < end }
                    .sortedBy { it.startTime }
                    .map {
                        OtherNutrition(
                            id = it.metadata.id,
                            name = it.name.orEmpty().ifBlank { "Nutrition record" },
                            source = health.sourceLabel(it.metadata.dataOrigin.packageName),
                            time = it.startTime.atZone(zone),
                            kcal = it.energy?.inKilocalories,
                        )
                    }.toList()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _otherNutrition.value = emptyList()
                _logIssues.value = emptyMap()
            }
        }
    }

    override fun type(text: String) = updateDraft(_selected.value.id) { it.copy(text = text) }

    internal fun changeFromCard(ids: List<String>, name: String?) {
        if (_action.value.busy || ids.isEmpty()) return
        updateDraft(_selected.value.id) { it.copy(text = com.piyushdoorwar.ahaarly.data.db.changeDraft(ids, name, it.text)) }
    }

    internal fun logAgain(foodIds: List<String>, drinkIds: List<String> = emptyList()) {
        val chat = _selected.value
        runAction {
            if (!container.chat.logAgain(chat.id, chat.daily, foodIds, drinkIds, ZonedDateTime.now()))
                showError("A logged item is no longer available. Choose it again.")
        }
    }

    internal fun addBarcodeProposal(row: FoodEntry, onSaved: (FoodEntry) -> Unit) {
        val chat = _selected.value
        runAction(status = "Adding scan to chat…") {
            val saved = container.chat.saveBarcodeProposal(
                chat.id, chat.daily, row, container.settings.values.first(), ZonedDateTime.now(),
            )
            onSaved(saved)
        }
    }

    override fun appendDictation(draftId: String, transcript: String) {
        updateDraft(draftId) { draft ->
            val separator = if (draft.text.isNotEmpty() && !draft.text.last().isWhitespace()) " " else ""
            draft.copy(text = draft.text + separator + transcript, dictated = true)
        }
    }

    override fun deleteCameraTarget(uri: Uri) = photos.deleteCameraTarget(uri)

    override fun removePhoto(file: File) {
        updateDraft(_selected.value.id) { it.copy(photos = it.photos - file) }
        file.delete()
    }

    override fun prepareCamera(): CameraTarget? = try {
        photos.cameraTarget()
    } catch (_: Exception) {
        showError("Couldn't open a file for the camera.")
        null
    }

    override fun showError(message: String) {
        _action.value = ChatAction(error = message)
    }

    override fun attach(draftId: String, uris: List<Uri>, camera: Boolean) {
        if (_action.value.busy) {
            if (camera) uris.forEach(photos::deleteCameraTarget)
            return
        }
        val slots = PhotoPolicy.MAX_ATTACHMENTS - (_drafts.value[draftId]?.allPhotos?.size ?: 0)
        if (slots <= 0 || uris.isEmpty()) {
            if (camera) uris.forEach(photos::deleteCameraTarget)
            return
        }
        runAction {
            try {
                for (uri in uris.take(slots)) {
                    val file = photos.stage(uri)
                    updateDraft(draftId) { it.copy(photos = it.photos + file) }
                }
            } finally {
                if (camera) uris.forEach(photos::deleteCameraTarget)
            }
        }
    }

    override fun stopReply() {
        var shouldCancel = false
        _action.update { current ->
            if (!current.canStopReply) current
            else {
                shouldCancel = true
                current.stoppingReply()
            }
        }
        if (shouldCancel) actionJob?.cancel()
    }

    override fun send() = send(turnId = null, choice = null)

    fun retryReply(id: String) = send(turnId = id, choice = null)

    fun discardReply(id: String) {
        val chatId = _selected.value.id
        runAction { container.chat.discardUnanswered(chatId, id) }
    }

    /** SK-44: a choice card answer is sent as a normal message with the chosen labels. */
    fun answerChoice(labels: List<String>, values: List<String>) {
        if (labels.isEmpty() || values.isEmpty()) return
        send(turnId = null, choice = ChoiceAnswer(labels.joinToString(", "), values))
    }

    internal fun logPlannedMeal(planId: String, index: Int) {
        if (_action.value.busy) return
        val projection = mealPlans.value ?: return
        val plan = projection.active(actualToday().toString())?.takeIf { it.id == planId && it.chatId == _selected.value.id } ?: return
        val meal = plan.plan.meals.getOrNull(index) ?: return
        val link = PlanMealLink(planId, index)
        if (projection.state(link) != PlanMealState.AVAILABLE) return
        val text = "Had ${meal.slot} as planned: " + meal.items.joinToString(", ") { "${it.name} (${it.portion})" }
        send(turnId = null, choice = null, plannedMeal = link, plannedText = text)
    }

    internal fun discardMealPlan(planId: String) {
        val chat = _selected.value.id
        runAction(status = "Discarding plan…", planActionId = planId) {
            if (!container.chat.discardMealPlan(planId, chat))
                showError("This plan is no longer active.")
        }
    }

    internal fun sendPlanSuggestion(day: LocalDate, hasLogged: Boolean) {
        if (_action.value.busy || day != actualToday() || _selected.value.daily != day) return
        val (enabled, dismissed) = mealSuggestionSettings.value ?: return
        val projection = mealPlans.value ?: return
        val text = mealPlanSuggestionText(day, day, enabled, dismissed, projection, hasLogged) ?: return
        send(turnId = null, choice = null, plannedText = text, nudge = true)
    }

    private fun send(turnId: String?, choice: ChoiceAnswer?, plannedMeal: PlanMealLink? = null, plannedText: String? = null, nudge: Boolean = false) {
        if (_action.value.busy) return
        dismissLabelEditor()
        dismissProductPhotoSelection()
        val chat = _selected.value
        val draft = plannedText?.let { ChatDraft(text = it) } ?: choice?.let { ChatDraft(text = it.text) } ?: (_drafts.value[chat.id] ?: ChatDraft())
        if (turnId == null && draft.text.isBlank() && draft.photos.isEmpty()) return
        val pending = if (turnId == null) PendingSend(RecordIds.new(), chat.id, draft, choice == null && plannedMeal == null && !nudge) else null
        runAction(sending = true, status = if (nudge) planSuggestionFeedback(draft.text, true, true, null).label else null,
            pendingSend = pending, planActionId = plannedMeal?.planId,
            planMealIndex = plannedMeal?.mealIndex, planGenerationChatId = chat.id.takeIf { nudge }) {
            if (turnId != null && dao.message(turnId)?.let { it.chat_id == chat.id && it.awaiting_reply && ReplyFailure.canRetry(it.reply_failure) } != true) {
                return@runAction
            }
            val settings = container.settings.values.first()
            val now = ZonedDateTime.now()
            if (nudge && (!settings.mealPlanSuggestion ||
                    settings.mealPlanDismissedDay == DayBoundary.dayOf(now.toInstant(), now.zone).toString())) return@runAction
            val quick = if (turnId == null && choice == null && plannedMeal == null && !nudge && draft.photos.isEmpty())
                container.chat.quickRead(draft.text.trim(), settings, chat.daily, now) else null
            if (quick?.complete == true) {
                container.chat.saveLocalTurn(chat.id, chat.daily, draft.text.trim(), quick, settings, now, requireNotNull(pending).id)
                consumeComposerDraft(chat.id, draft)
                return@runAction
            }
            val labelReads = if (turnId == null && draft.photos.isNotEmpty()) {
                _action.value = _action.value.copy(status = "Reading your photos…")
                draft.photos.map { photo ->
                    try { container.photos.readLabel(photo) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
            } else emptyList()
            // RSI-06: keep the entire unsent draft so attachment removal is an explicit
            // user choice, not an automatic selection or a guessed multi-pack merge.
            val decoded = draft.photos.zip(labelReads).map { (photo, read) ->
                read?.barcodes ?: try { container.photos.decodedBarcodes(photo) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
            if (labelReads.isNotEmpty()) {
                val issue = com.piyushdoorwar.ahaarly.data.db.DayLabelRouting.identityIssue(labelReads, decoded = decoded)
                if (issue != null) {
                    val choices = com.piyushdoorwar.ahaarly.data.db.DayLabelRouting.productChoices(labelReads, decoded)
                    if (choices.isNotEmpty() && _selected.value.id == chat.id && _drafts.value[chat.id] == draft) {
                        _productPhotoSelection.value = ProductPhotoSelection(chat.id, draft, choices)
                    }
                    _action.value = ChatAction(labelHint = issue.reason + " Your draft is unchanged.")
                    return@runAction
                }
            }
            val singleLabel = labelReads.singleOrNull()
            if (turnId == null && choice == null && plannedMeal == null && !nudge && singleLabel != null) {
                if (container.chat.tryLocalLabelTurn(chat.id, chat.daily, draft.text.trim(), draft.photos,
                        settings, now, requireNotNull(pending).id) { singleLabel }) {
                    consumeComposerDraft(chat.id, draft)
                    return@runAction
                }
                _action.value = _action.value.copy(status = "Checking packaged food…")
                val editor = container.chat.localLabelEditor(draft.text, singleLabel)
                if (editor != null && _selected.value.id == chat.id && _drafts.value[chat.id] == draft) {
                    _labelEditor.value = LabelEditorState(chat.id, draft, singleLabel, editor, requireNotNull(pending).id)
                    return@runAction
                }
            }
            val sessionToken = container.sessions.useSaved()
            val localHint = singleLabel?.reading?.let { label ->
                com.piyushdoorwar.ahaarly.core.chat.LocalLabelEntry.hint(draft.text, label, sessionToken != null)
            }
            if (turnId == null && choice == null && plannedMeal == null && !nudge && localHint != null) {
                _action.value = ChatAction(labelHint = localHint)
                return@runAction
            }
            if (sessionToken == null) {
                if (quick != null) {
                    container.chat.saveLocalTurn(chat.id, chat.daily, draft.text.trim(), quick, settings, now, requireNotNull(pending).id)
                    consumeComposerDraft(chat.id, draft)
                    return@runAction
                }
                if (turnId != null) dao.failReply(turnId, ClaudeErrorReason.AUTH)
                else _action.value = ChatAction(error = if (draft.photos.isNotEmpty())
                    "Sign in again to use AI. Your photo stays in the draft."
                    else "Sign in again to use AI.")
                return@runAction
            }
            val requestId = turnId ?: container.chat.startTurn(chat.id, chat.daily, draft.text.trim(), draft.photos, now, choice?.values,
                requireNotNull(pending).id, plannedMeal, nudge, labelReads = labelReads)
            _action.value = _action.value.copy(turnId = requestId)
            if (nudge) {
                try {
                    container.settings.dismissMealPlanSuggestion(DayBoundary.dayOf(now.toInstant(), now.zone))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The durable request marker already suppresses the suggestion.
                }
            }
            if (turnId == null) {
                val inputMode = when {
                    draft.photos.isNotEmpty() && draft.dictated -> "photo_and_dictation"
                    draft.photos.isNotEmpty() -> "with_photo"
                    draft.dictated -> "with_dictation"
                    else -> "text_only"
                }
                container.telemetry.recordFeature("chat_message_sent", "day_chat", detail = inputMode)
                if (choice == null && plannedMeal == null && !nudge) consumeComposerDraft(chat.id, draft)
            }
            val error = try {
                val text = StringBuilder()
                container.chat.complete(chat.id, requestId, sessionToken, settings, now, onText = { chunk ->
                    val next = text.append(chunk).toString()
                    _action.update { it.copy(replyText = next, status = null) }
                }, onStatus = { status ->
                    // LT-02: name the lookup while it runs; the next reply streams fresh.
                    text.clear()
                    _action.update { it.copy(replyText = "", status = status) }
                }, onCommitting = { _action.update { it.copy(sending = false) } }, explicitRetry = turnId != null,
                    preflightReads = labelReads.takeIf { turnId == null },
                    preflightDecoded = decoded.takeIf { turnId == null })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = claudeFailure(e)
                container.telemetry.recordClaudeError("day_chat", e, failure)
                if (ReplyFailure.showsDetail(failure.reason)) _failureDetails.update { it + (requestId to claudeError(e)) }
                failure.reason
            } finally {
                container.requestCreditsRefresh()
            }
            if (error == null) _failureDetails.update { it - requestId }
            if (error != null) {
                dao.failReply(requestId, error)
                if (ReplyFailure.needsCredits(error)) container.requestInsufficientCreditsPrompt()
            }
            // Spec 14: titling runs on its own and never blocks or fails the chat.
            if (error == null) viewModelScope.launch {
                try {
                    container.chat.autoTitleIfDue(chat.id, sessionToken, settings)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (ReplyFailure.needsCredits(claudeFailure(e).reason)) {
                        container.requestInsufficientCreditsPrompt()
                    }
                } finally {
                    container.requestCreditsRefresh()
                }
            }
        }
    }

    internal fun edit(original: FoodEntry, row: FoodEntry, changedNutrients: Set<String>,
        onSaved: () -> Unit, onFailed: (ProposalEditFailure) -> Unit) =
        mutateProposal(ProposalEditOperation.APPLY, onSaved, onFailed) {
            container.drinks.editProposalFood(original, row) {
                container.packaged.editReview(original, row, changedNutrients)
                dao.updateEntries(listOf(row.copy(updated_at = System.currentTimeMillis())))
            }
            original.proposal_message_id?.let { dao.message(it) }?.takeIf { it.ai_model != null }?.let {
                container.telemetry.recordReview("user_edited", it.prompt_version, it.ai_model,
                    editBucket = com.piyushdoorwar.ahaarly.core.telemetry.calorieEditBucket(original.kcal, row.kcal))
            }
        }

    internal fun removeItem(original: FoodEntry, onSaved: () -> Unit, onFailed: (ProposalEditFailure) -> Unit) =
        mutateProposal(ProposalEditOperation.REMOVE, onSaved, onFailed) {
            container.drinks.editProposalFood(original, null) { dao.removeProposalItem(original.id) }
            original.proposal_message_id?.let { dao.message(it) }?.takeIf { it.ai_model != null }?.let {
                container.telemetry.recordReview("user_edited", it.prompt_version, it.ai_model,
                    editBucket = com.piyushdoorwar.ahaarly.core.telemetry.calorieEditBucket(original.kcal, 0.0))
            }
        }

    fun discard(messageId: String) = runAction {
        val origin = dao.message(messageId)
        val hadProposal = dao.proposalEntries(messageId).any { it.status == "proposed" } ||
            container.database.drinkDao().proposal(messageId).any { it.status == "proposed" }
        container.database.withTransaction {
            if (dao.message(messageId)?.isCopiedReply() == true) dao.resolveProposal(messageId, "user_discarded")
            dao.discardProposal(messageId)
            container.database.drinkDao().discard(messageId)
        }
        if (hadProposal && origin?.ai_model != null) container.telemetry.recordReview("discarded", origin.prompt_version, origin.ai_model, proposalId = messageId)
    }

    internal fun skipPackagedSave(entryId: String) = runAction { container.packaged.skip(entryId) }

    internal fun undoPackagedSave(entryId: String) = runAction { container.packaged.undo(entryId) }

    internal fun addPackagedDetails(entryId: String, food: MyFood, onSaved: (Boolean) -> Unit) = runAction(status = "Saving on this device…") {
        if (container.packaged.details(entryId, food)) {
            // A successful capture edit or an existing-food match is not a new library save.
            onSaved(dao.action(packagedSaveId(entryId))?.state == "created")
            flushPackagedShares()
        }
        else showError("Complete the brand, pack size and nutrition before saving, or reopen the current proposal.")
    }

    /** PK-17/18: the local outbox is recovered on chat open as well as after a save. */
    internal fun flushPackagedShares() {
        viewModelScope.launch {
            shareMutex.withLock {
                try {
                    val settings = container.settings.values.first()
                    val owner = settings.account?.id
                    for (row in dao.pendingPackagedShares()) {
                        val pending = row.packagedShare()
                        val decision = catalogShareDecision(settings.shareCatalogProducts, settings.catalogSharingNoticeSeen,
                            pending?.owner, owner)
                        if (decision == CatalogShareDecision.BLOCKED || pending == null) {
                            dao.transitionAction(row.id, row.state, "not_shared")
                            continue
                        }
                        // Older receipts stored no draft timestamp. Their owning message supplies an age bound.
                        val createdAt = pending.createdAt ?: dao.message(row.message_id)?.created_at ?: 0L
                        if (catalogDraftExpired(createdAt)) {
                            dao.transitionAction(row.id, row.state, "not_shared")
                            continue
                        }
                        if (decision == CatalogShareDecision.CONSENT) continue
                        if (row.state == "consent" && dao.transitionAction(row.id, "consent", "ready") != 1) continue
                        CatalogDraftWorker.enqueueTracked(getApplication(), pending.owner, pending.draft, row.id, createdAt)
                        dao.transitionAction(row.id, "ready", "queued")
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { showError("Food saved. Sharing couldn't be queued; reopen the chat to retry.") }
            }
        }
    }

    internal fun decideCatalogShare(allow: Boolean) {
        viewModelScope.launch {
            try {
                if (allow) {
                    if (container.settings.values.first().shareCatalogProducts)
                        container.settings.markCatalogSharingNoticeSeen()
                    flushPackagedShares()
                } else {
                    container.settings.setShareCatalogProducts(false)
                    CatalogDraftWorker.cancelPendingAndWait(getApplication())
                    dao.cancelPackagedShares()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { showError("Couldn't save your sharing preference. Try again.") }
        }
    }

    internal fun editDrink(original: DrinkEntry, edited: DrinkEntry, onSaved: () -> Unit,
        onFailed: (ProposalEditFailure) -> Unit) = mutateProposal(ProposalEditOperation.APPLY, onSaved, onFailed) {
        container.drinks.updateProposalDrink(original, edited)
        original.proposalMessageId?.let { dao.message(it) }?.takeIf { it.ai_model != null }?.let {
            container.telemetry.recordReview("user_edited", it.prompt_version, it.ai_model)
        }
    }
    internal fun removeDrink(row: DrinkEntry, onSaved: () -> Unit,
        onFailed: (ProposalEditFailure) -> Unit) = mutateProposal(ProposalEditOperation.REMOVE, onSaved, onFailed) {
        container.drinks.removeProposalDrink(row)
        row.proposalMessageId?.let { dao.message(it) }?.takeIf { it.ai_model != null }?.let {
            container.telemetry.recordReview("user_edited", it.prompt_version, it.ai_model)
        }
    }

    private fun mutateProposal(operation: ProposalEditOperation, onSaved: () -> Unit,
        onFailed: (ProposalEditFailure) -> Unit, mutate: suspend () -> Unit) {
        if (_action.value.busy) { onFailed(ProposalEditFailure("Another action is in progress. Try again.")); return }
        runAction(status = operation.progress) {
            try {
                mutate()
            } catch (e: CancellationException) {
                onFailed(ProposalEditFailure("Action interrupted. Reopen the proposal to check its current state.", stale = true))
                throw e
            } catch (_: StaleProposalEdit) {
                onFailed(ProposalEditFailure("This proposal has changed. Cancel and reopen the current item.", stale = true))
                return@runAction
            } catch (_: Exception) {
                onFailed(ProposalEditFailure(operation.failure))
                return@runAction
            }
            onSaved()
        }
    }

    internal fun approve(entries: List<FoodEntry>, drinkRows: List<DrinkEntry>, linked: List<DrinkEntry>,
        saveFood: MyFood? = null,
        catalogDraft: com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission? = null,
        onLocalSaved: () -> Unit = {}) {
        val chat = _selected.value.id
        runAction(status = "Saving on this device…") {
            var newlySaved = false
            var libraryFailed = false
            val messageId = entries.firstOrNull()?.proposal_message_id ?: drinkRows.firstOrNull()?.proposalMessageId
            val origin = messageId?.let { dao.message(it) }
            if (!container.sync.approve(entries, drinkRows, ZoneId.systemDefault(), ::canRead, linked) {
                if (saveFood != null) {
                    try {
                        newlySaved = container.database.withTransaction {
                            if (saveFood.barcode?.let { foodRepository.findByBarcode(it) } == null) {
                                foodRepository.save(saveFood); true
                            } else false
                        }
                        if (newlySaved) container.savedFoodFeedback.committed()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { libraryFailed = true }
                }
                _action.value = _action.value.copy(status = "Syncing…")
                onLocalSaved()
            }) {
                if (origin?.ai_model != null)
                    container.telemetry.recordReview("review_blocked", origin.prompt_version, origin.ai_model)
                showError("This proposal changed. Review the current entries before saving.")
                return@runAction
            }
            if (origin?.ai_model != null) {
                val foodStates = entries.map { dao.entry(it.editOriginal()?.id ?: it.id)?.status }
                val drinkStates = drinkRows.map { container.database.drinkDao().entry(it.id)?.status }
                val pending = foodStates.any { it != "synced" } || drinkStates.any { it !in setOf("synced", "local") }
                container.telemetry.recordReview("confirmed", origin.prompt_version, origin.ai_model, pending, proposalId = messageId)
            }
            flushPackagedShares()
            if (entries.isNotEmpty()) {
                container.telemetry.recordFeature(
                    "proposal_confirmed", "day_chat", detail = "food", secondary = entries.size.toDouble(),
                )
            }
            if (drinkRows.isNotEmpty()) {
                container.telemetry.recordFeature(
                    "proposal_confirmed", "day_chat", detail = "drink", secondary = drinkRows.size.toDouble(),
                )
            }
            if (newlySaved && saveFood != null) container.telemetry.recordFeature(
                "my_food_saved", "barcode", detail = "barcode", secondary = 1.0,
            )
            val additions = entries.filter { it.edit_snapshot == null && dao.action(packagedSaveId(it.id)) == null }
            if (additions.isNotEmpty()) chatActions.suggest(chat, additions, foodRepository.snapshot())
            if (libraryFailed) showError("Food logged. Couldn't save it to My Foods.")
            if (newlySaved && catalogDraft != null) {
                try {
                    val settings = container.settings.values.first()
                    val owner = settings.account?.id
                    if (settings.shareCatalogProducts && owner != null) {
                        CatalogDraftWorker.enqueue(getApplication(), owner, catalogDraft)
                        if (!settings.catalogSharingNoticeSeen) container.settings.markCatalogSharingNoticeSeen()
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { showError("Food saved. Sharing couldn't be queued.") }
            }
        }
    }

    internal fun approveManual(row: FoodEntry, saveFood: MyFood? = null,
        catalogDraft: com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission? = null,
        onLocalSaved: () -> Unit = {}) = runAction(status = "Saving on this device…") {
        var newlySaved = false
        var libraryFailed = false
        container.sync.approveNew(row, ZoneId.systemDefault(), ::canRead) {
            if (saveFood != null) {
                try {
                    newlySaved = container.database.withTransaction {
                        if (saveFood.barcode?.let { foodRepository.findByBarcode(it) } == null) {
                            foodRepository.save(saveFood); true
                        } else false
                    }
                    if (newlySaved) container.savedFoodFeedback.committed()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { libraryFailed = true }
            }
            _action.value = _action.value.copy(status = "Syncing…")
            onLocalSaved()
        }
        visibleDay?.let(::refreshOtherNutrition)
        // Diagnostics do not gate or redefine a local save.
        viewModelScope.launch {
            try {
                container.telemetry.recordFeature("proposal_confirmed", "day_chat", detail = "food", secondary = 1.0)
                if (newlySaved && saveFood != null) container.telemetry.recordFeature(
                    "my_food_saved", "barcode", detail = if (saveFood.barcode != null) "barcode" else "manual_edit")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { }
        }
        if (libraryFailed) showError("Food logged. Couldn't save it to My Foods.")
        if (newlySaved && catalogDraft != null) {
            try {
                val settings = container.settings.values.first()
                val owner = settings.account?.id
                if (settings.shareCatalogProducts && owner != null) {
                    com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftWorker.enqueue(getApplication(), owner, catalogDraft)
                    if (!settings.catalogSharingNoticeSeen) container.settings.markCatalogSharingNoticeSeen()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { showError("Food saved. Sharing couldn't be queued.") }
        }
    }

    fun approveLogEdit(original: FoodEntry, edited: FoodEntry, linked: DrinkEntry?, onLocalSaved: () -> Unit = {}) =
        runAction(status = "Saving on this device…") {
        container.sync.approveEdit(original, edited, linked, ZoneId.systemDefault(), ::canRead) {
            _action.value = _action.value.copy(status = "Syncing…")
            onLocalSaved()
        }
        visibleDay?.let(::refreshOtherNutrition)
    }

    fun retryTurnSync(foodIds: List<String>, drinkIds: List<String>) = runAction(status = "Updating Health Connect…") {
        val zone = ZoneId.systemDefault()
        foodIds.distinct().forEach { container.sync.retryEntry(it, zone, ::canRead) }
        drinkIds.distinct().forEach { container.drinks.retry(it) }
        visibleDay?.let(::refreshOtherNutrition)
    }

    internal fun retryLogEntry(day: LocalDate, entry: FoodEntry) {
        val target = LogRetryTarget.from(entry) ?: return
        if (target.operation != com.piyushdoorwar.ahaarly.core.health.NutritionRetryOperation.WRITE) return
        startLogRetry(FoodLogRetryFeedback(day, listOf(target))) {
            container.sync.retryEntry(entry.id, ZoneId.systemDefault(), ::canRead)
        }
    }

    internal fun retryLogRemoval(day: LocalDate, entry: FoodEntry) {
        val target = LogRetryTarget.from(entry) ?: return
        if (target.operation != com.piyushdoorwar.ahaarly.core.health.NutritionRetryOperation.DELETE) return
        startLogRetry(FoodLogRetryFeedback(day, listOf(target))) {
            container.sync.delete(entry, null)
        }
    }

    private fun startLogRetry(initial: FoodLogRetryFeedback,
        retry: suspend () -> Unit) {
        if (_action.value.busy) return
        _logRetry.value = initial
        runAction(status = initial.message, keepLogRetry = true) {
            try {
                retry()
                val current = initial.targets.associate { it.id to dao.entry(it.id) }
                _logRetry.value = initial.finish(current)
            } catch (e: CancellationException) {
                _logRetry.value = initial.interrupted()
                throw e
            } catch (_: Exception) {
                _logRetry.value = initial.interrupted()
            } finally {
                visibleDay?.let(::refreshOtherNutrition)
            }
        }
    }

    private val _logRemoval = MutableStateFlow<LogRemovalAttempt?>(null)
    internal val logRemoval = _logRemoval.asStateFlow()

    private val _logRetry = MutableStateFlow<FoodLogRetryFeedback?>(null)
    internal val logRetry = _logRetry.asStateFlow()

    internal fun requestLogRemoval(entry: FoodEntry, linked: DrinkEntry?) {
        if (!_action.value.busy && _logRemoval.value == null) _logRemoval.value = LogRemovalAttempt(entry, linked)
    }

    internal fun dismissLogRemoval(id: String) {
        if (_logRemoval.value?.canDismiss(id) == true) _logRemoval.value = null
    }

    internal fun confirmLogRemoval(id: String) {
        if (_action.value.busy) return
        val attempt = _logRemoval.value?.begin(id) ?: return
        _logRemoval.value = attempt
        runAction(status = "Removing on this device…") {
            executeLogRemoval(
                onCommitted = {
                    if (_logRemoval.value == attempt) _logRemoval.value = null
                    _action.value = _action.value.copy(status = "Updating Health Connect…")
                },
                onLocalFailure = { message, stale ->
                    if (_logRemoval.value == attempt) _logRemoval.value = attempt.failed(message, stale)
                },
                onSyncFailure = ::showError,
                remove = { committed -> container.sync.delete(attempt.entry, attempt.linked, committed) },
            )
            visibleDay?.let(::refreshOtherNutrition)
        }
    }

    fun removeLogged(reviewed: FoodEntry, actionId: String? = null, linked: DrinkEntry? = null) = runAction(status = "Updating Health Connect…") {
        val generation = container.telemetry.actionLearningGeneration()
        val error = container.sync.delete(reviewed, linked)
        if (error == null && actionId != null) {
            val row = dao.action(actionId)
            if (resolveAction(actionId, "confirmed") && row != null) recordExecutedAiAction(row, generation)
        }
        if (error != null) showError(error)
        visibleDay?.let(::refreshOtherNutrition)
    }

    private fun canRead(day: LocalDate) = foreground && visibleDay == day

    /** HC-20: retry every day that has entries missing from Health Connect. */
    internal fun retryAll(day: LocalDate) {
        if (_action.value.busy) return
        val rows = unsynced.value
        startLogRetry(FoodLogRetryFeedback(day, rows.mapNotNull(LogRetryTarget::from), all = true)) {
            NutritionRetrySelection.retryAffectedDays(
                loadDates = { rows.map(FoodEntry::date) },
                retryDay = { date -> container.sync.retry(date, ZoneId.systemDefault(), ::canRead) },
            )
        }
    }

    private val _orphanRecovery = MutableStateFlow<OrphanRecoveryAttempt?>(null)
    internal val orphanRecovery = _orphanRecovery.asStateFlow()

    internal fun requestOrphanRemoval(day: LocalDate, record: OrphanRecord) {
        if (_action.value.busy || _orphanRecovery.value?.busy == true) return
        _orphanRecovery.value = OrphanRecoveryAttempt(day, record, OrphanRecoveryKind.REMOVE)
    }

    internal fun dismissOrphanRemoval(day: LocalDate, recordId: String) {
        val attempt = _orphanRecovery.value ?: return
        if (attempt.kind == OrphanRecoveryKind.REMOVE && attempt.matches(day, recordId) && !attempt.busy)
            _orphanRecovery.value = null
    }

    internal fun confirmOrphanRemoval(day: LocalDate, recordId: String) {
        val attempt = _orphanRecovery.value ?: return
        if (attempt.kind == OrphanRecoveryKind.REMOVE && attempt.matches(day, recordId))
            startOrphanRecovery(attempt)
    }

    internal fun restoreOrphan(day: LocalDate, record: OrphanRecord) {
        if (_action.value.busy || _orphanRecovery.value?.busy == true || record.entry == null) return
        startOrphanRecovery(OrphanRecoveryAttempt(day, record, OrphanRecoveryKind.RESTORE))
    }

    private fun startOrphanRecovery(review: OrphanRecoveryAttempt) {
        if (_action.value.busy || _orphanRecovery.value?.busy == true) return
        val attempt = review.begin() ?: return
        _orphanRecovery.value = attempt
        runAction(status = attempt.kind.progress) {
            try {
                val failure = executeOrphanRecovery(attempt.kind) {
                    val fresh = readOrphanForRecovery(attempt)
                    if (attempt.kind == OrphanRecoveryKind.RESTORE) {
                        val entry = fresh.entry ?: throw StaleOrphanRecovery()
                        container.database.withTransaction {
                            if (dao.entry(entry.id) != null) throw StaleOrphanRecovery()
                            dao.insertEntries(listOf(entry))
                        }
                    } else {
                        // A Health Connect operation cannot share a transaction with Room.
                        if (fresh.entry?.id?.let { dao.entry(it) != null } == true) throw StaleOrphanRecovery()
                        container.health.deleteRecord(fresh.recordId)
                    }
                }
                if (failure == null) {
                    if (visibleDay == attempt.day) {
                        readJob?.cancel()
                        _orphans.value = _orphans.value.filterNot { it.recordId == attempt.record.recordId }
                    }
                    if (_orphanRecovery.value == attempt) _orphanRecovery.value = null
                    visibleDay?.let(::refreshOtherNutrition)
                } else {
                    if (_orphanRecovery.value == attempt) _orphanRecovery.value = attempt.failed(failure)
                    if (failure.stale) {
                        if (attempt.kind == OrphanRecoveryKind.RESTORE) showError(failure.message)
                        visibleDay?.let(::refreshOtherNutrition)
                    }
                }
            } catch (e: CancellationException) {
                if (_orphanRecovery.value == attempt) _orphanRecovery.value = attempt.failed(
                    OrphanRecoveryFailure("Recovery interrupted. Review the current record before trying again.", stale = true))
                throw e
            }
        }
    }

    /** HC-19 / FL-18: revalidate ownership and identity on the visible day before acting. */
    private suspend fun readOrphanForRecovery(attempt: OrphanRecoveryAttempt): OrphanRecord {
        if (!canRead(attempt.day)) throw OrphanRecoveryUnavailable()
        val health = container.health
        val granted = health.grantedPermissions()
        if (health.readPermission !in granted ||
            (attempt.kind == OrphanRecoveryKind.REMOVE && health.writePermission !in granted)) throw SecurityException()
        val zone = ZoneId.systemDefault()
        val start = DayBoundary.startOf(attempt.day, zone).toInstant()
        val end = DayBoundary.endExclusive(attempt.day, zone).toInstant()
        val record = health.readRange(start, end).firstOrNull {
            it.metadata.id == attempt.record.recordId && it.startTime >= start && it.startTime < end
        } ?: throw StaleOrphanRecovery()
        if (!canRead(attempt.day)) throw OrphanRecoveryUnavailable()
        val clientId = record.metadata.clientRecordId
        val localExists = clientId?.let { dao.entry(it) != null } == true
        if (!matchesOrphanTarget(attempt.record, record.metadata.id, clientId,
                record.metadata.dataOrigin.packageName == health.ownPackageName, localExists)) throw StaleOrphanRecovery()
        if (!canRead(attempt.day)) throw OrphanRecoveryUnavailable()
        return orphan(record, attempt.day, zone)
    }

    private fun orphan(record: NutritionRecord, date: LocalDate, zone: ZoneId): OrphanRecord {
        val values = NutritionRecordMapper.readNutrients(record)
        val name = record.name.orEmpty().ifBlank { "Nutrition record" }
        val offset = record.startZoneOffset ?: zone.rules.getOffset(record.startTime)
        val now = System.currentTimeMillis()
        val entry = record.metadata.clientRecordId?.let { clientId ->
            FoodEntry(
                id = clientId, date = date.toString(), eaten_at = record.startTime.toEpochMilli(),
                eaten_at_offset = offset.totalSeconds, meal_type = NutritionRecordMapper.mealOf(record.mealType).key,
                name = name, brand = null, quantity = 1.0, unit = "serving",
                kcal = values["kcal"] ?: 0.0, protein_g = values["protein_g"] ?: 0.0, carbs_g = values["carbs_g"] ?: 0.0,
                fat_g = values["fat_g"] ?: 0.0, fiber_g = values["fiber_g"],
                nutrients = Json.encodeToString(values.filterKeys { NutrientCatalog[it]?.core == false }),
                confidence = "high", note = null, source = "manual", proposal_message_id = null, status = "synced",
                hc_record_id = record.metadata.id, hc_version = record.metadata.clientRecordVersion.coerceAtLeast(1),
                synced_at = now, created_at = now, updated_at = now,
            )
        }
        return OrphanRecord(record.metadata.id, name, record.startTime.atZone(zone), values["kcal"], entry)
    }

    suspend fun entry(id: String) = dao.entry(id)

    suspend fun offerAction(row: ChatActionRow) = dao.transitionAction(row.id, "ready", "offered") == 1

    suspend fun markLogShown(row: ChatActionRow) = dao.transitionAction(row.id, "ready", "shown")

    fun dismissAction(id: String) = viewModelScope.launch { resolveAction(id, "dismissed") }

    /** LK-24/26: the card waits for the actual transition and never dismisses another offer. */
    internal suspend fun dismissFoodReview(reviewed: ChatActionRow): Boolean {
        val chatId = _selected.value.id
        val row = dao.action(reviewed.id) ?: return false
        val message = dao.message(row.message_id) ?: return false
        if (row.message_id != reviewed.message_id || row.type != reviewed.type ||
            row.type !in setOf("save_food", "suggest_food", "delete_entry") ||
            message.role != "assistant" || message.chat_id != chatId || _selected.value.id != chatId ||
            row.state !in setOf("ready", "offered")) return false
        return dao.transitionAction(row.id, row.state, "dismissed") == 1
    }

    // MP-35: scope feedback to the exact offer and keep the persisted transition authoritative.
    private suspend fun currentAvoidedFoodOffer(id: String, chatId: String): ChatActionRow? {
        val row = dao.action(id) ?: return null
        val message = dao.message(row.message_id) ?: return null
        return row.takeIf {
            it.type == "add_avoided_food" && it.state in setOf("ready", "offered") &&
                message.role == "assistant" && message.chat_id == chatId && _selected.value.id == chatId
        }
    }

    internal fun dismissAvoidedFood(id: String) {
        val chatId = _selected.value.id
        runAction(status = "Dismissing…", preferenceActionId = id, preferenceDismissing = true) {
            val row = currentAvoidedFoodOffer(id, chatId)
            if (row == null || dao.transitionAction(id, row.state, "dismissed") != 1)
                showError("Couldn't confirm dismissal. Check this suggestion before trying again.")
        }
    }

    internal fun confirmAvoidedFood(id: String) {
        val chatId = _selected.value.id
        runAction(status = "Saving on this device…", preferenceActionId = id) {
            val row = currentAvoidedFoodOffer(id, chatId)
            val accountId = container.settings.values.first().account?.id
            if (row == null || accountId == null) {
                showError("This preference suggestion is no longer available. Review Foods I avoid in Profile.")
                return@runAction
            }
            val generation = container.telemetry.actionLearningGeneration()
            val result = withContext(NonCancellable) {
                confirmPersonalLearning(row,
                    transition = { previous, next -> dao.transitionAction(id, previous, next) == 1 },
                    persist = { name -> container.settings.addAvoidedFood(name, accountId) })
            }
            when (result) {
                PersonalLearningResult.REJECTED -> showError("Couldn't add this food. Review Foods I avoid in Profile.")
                PersonalLearningResult.UNCERTAIN -> showError("Check Foods I avoid in Profile before trying again.")
                PersonalLearningResult.UNAVAILABLE -> showError("This preference suggestion is no longer available. Review Foods I avoid in Profile.")
                PersonalLearningResult.CONFIRMED -> recordExecutedAiAction(row, generation)
            }
        }
    }

    internal suspend fun executeCopy(row: ChatActionRow, entryId: String? = null, write: (String) -> Boolean): CopyAttemptResult {
        if (row.type !in setOf("copy_entry", "copy_message", "copy_log") ||
            row.state !in setOf("ready", "offered", COPY_FAILED)) return CopyAttemptResult.UNAVAILABLE
        val details = Json.decodeFromString<ActionDetails>(row.payload)
        val text = if (entryId != null) {
            if (details.targets.none { it.id == entryId }) return CopyAttemptResult.UNAVAILABLE
            dao.entry(entryId)?.copyText()
        } else details.text
        if (text.isNullOrBlank()) return CopyAttemptResult.UNAVAILABLE
        // Reserve before touching the clipboard; confirm only after the OS accepts it.
        // A process death in the reserved state is uncertain, never auto-replayed.
        return withContext(NonCancellable) {
            runCopyAttempt(
                claim = { dao.transitionAction(row.id, row.state, COPY_IN_FLIGHT) == 1 },
                write = { write(text) },
                finish = { state -> dao.transitionAction(row.id, COPY_IN_FLIGHT, state) == 1 },
            )
        }
    }

    internal fun saveCardFood(ref: FoodReference, food: MyFood, onSaved: () -> Unit) = runAction(status = "Saving on this device…") {
        when (container.telemetry.observeSavedFoodEdit { targetedEdits.card(ref, food) }) {
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.COMMITTED -> {
                container.savedFoodFeedback.committed(edit = true)
                onSaved()
            }
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.ALREADY_MATCHES -> {
                android.widget.Toast.makeText(getApplication(), "Saved food already matches.", android.widget.Toast.LENGTH_SHORT).show()
                onSaved()
            }
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT ->
                showError("The saved food changed or the edit is invalid. Open its card again before editing.")
        }
    }

    internal fun saveEquivalent(ref: FoodReference, food: MyFood, measure: ServingMeasure, onSaved: () -> Unit) = runAction(status = "Saving on this device…") {
        when (container.telemetry.observeSavedFoodEdit { targetedEdits.equivalent(ref, food, measure) }) {
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.COMMITTED -> {
                container.savedFoodFeedback.committed(edit = true)
                onSaved()
            }
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.ALREADY_MATCHES -> {
                android.widget.Toast.makeText(getApplication(), "Saved food already matches.", android.widget.Toast.LENGTH_SHORT).show()
                onSaved()
            }
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT ->
                showError("The saved food changed or the equivalent is invalid. Open it again to review.")
        }
    }

    private suspend fun recordExecutedAiAction(row: ChatActionRow, generation: Long?) {
        if (generation == null) return
        // No observation for a manually created action or an offer without an acknowledged transition.
        try {
            if (dao.message(row.message_id)?.ai_model != null)
                container.telemetry.recordExecutedAction(row.id, generation)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* diagnostics must not change the committed outcome */ }
    }

    private suspend fun resolveAction(id: String, result: String): Boolean {
        val state = dao.action(id)?.state ?: return false
        return state in setOf("ready", "offered") && dao.transitionAction(id, state, result) == 1
    }

    fun manualFood(ref: FoodReference, day: LocalDate, amount: Double, unit: String) =
        manualEntry(ref.food, ref.id, day, amount, unit, MealType.UNKNOWN, null)

    fun newManualEntry(day: LocalDate): FoodEntry = unreviewedEntry(day, 1.0, "serving", MealType.UNKNOWN, null)

    fun manualEntry(
        food: MyFood, savedId: String?, day: LocalDate, amount: Double, unit: String, meal: MealType, time: LocalTime?,
    ): FoodEntry? {
        if (food.issues().isNotEmpty()) return null
        val values = food.scale(amount, unit) ?: return null
        return unreviewedEntry(day, amount, unit, meal, time).copy(
            name = requireNotNull(food.name), brand = food.brand, product_size = food.size,
            kcal = values.getValue("kcal"), protein_g = values.getValue("protein_g"),
            carbs_g = values.getValue("carbs_g"), fat_g = values.getValue("fat_g"),
            fiber_g = values["fiber_g"], nutrients = Json.encodeToString(values.filterKeys { NutrientCatalog[it]?.core == false }),
            source = if (savedId != null) "my_food" else "barcode", my_food_id = savedId,
        )
    }

    private fun unreviewedEntry(day: LocalDate, amount: Double, unit: String, meal: MealType, time: LocalTime?): FoodEntry {
        val now = ZonedDateTime.now()
        val eaten = com.piyushdoorwar.ahaarly.core.time.EntryTime.resolve(day, time, meal, now.toInstant(), now.zone)
        return FoodEntry(id = RecordIds.new(), date = day.toString(), eaten_at = eaten.toInstant().toEpochMilli(),
            eaten_at_offset = eaten.offset.totalSeconds, meal_type = meal.key, name = "", brand = null,
            quantity = amount, unit = unit, kcal = 0.0, protein_g = 0.0, carbs_g = 0.0, fat_g = 0.0, fiber_g = null, nutrients = "{}",
            confidence = "high", note = null, source = "manual", proposal_message_id = null,
            created_at = now.toInstant().toEpochMilli(), updated_at = now.toInstant().toEpochMilli())
    }

    private fun runAction(sending: Boolean = false, status: String? = null, pendingSend: PendingSend? = null,
        keepLogRetry: Boolean = false, planActionId: String? = null, planMealIndex: Int? = null,
        planGenerationChatId: String? = null, preferenceActionId: String? = null,
        preferenceDismissing: Boolean = false, block: suspend () -> Unit) {
        if (_action.value.busy) return
        if (!keepLogRetry) _logRetry.value = null
        _action.value = ChatAction(busy = true, sending = sending, status = status ?: if (sending) null else "Working…",
            pendingSend = pendingSend, planActionId = planActionId, planMealIndex = planMealIndex,
            planGenerationChatId = planGenerationChatId, preferenceActionId = preferenceActionId,
            preferenceDismissing = preferenceDismissing)
        actionJob = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                val stopped = _action.value
                if (stopped.turnId != null && stopped.stoppedPartial != null) {
                    withContext(NonCancellable) {
                        try {
                            container.chat.stopTurn(stopped.turnId, stopped.stoppedPartial)
                        } catch (failure: Exception) {
                            _action.value = ChatAction(error = "Couldn't save the stopped reply. You can retry or discard the message.")
                        }
                    }
                }
                throw e
            } catch (_: Exception) {
                _action.value = ChatAction(error = if (preferenceActionId == null) "Couldn't complete that action. Try again."
                    else if (preferenceDismissing) "Couldn't confirm dismissal. Check this suggestion before trying again."
                    else "Check Foods I avoid in Profile before trying again.")
            } finally {
                if (_action.value.busy) _action.value = ChatAction()
                else if (_action.value.error != null) {
                    _action.value = _action.value.copy(planActionId = planActionId, planMealIndex = planMealIndex,
                        planGenerationChatId = planGenerationChatId, preferenceActionId = preferenceActionId,
                        preferenceDismissing = preferenceDismissing)
                }
            }
        }
    }

    private fun updateDraft(id: String, change: (ChatDraft) -> ChatDraft) {
        setDrafts(_drafts.value + (id to change(_drafts.value[id] ?: ChatDraft())))
    }

    private fun actualToday(): LocalDate = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
}
