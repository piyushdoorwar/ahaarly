package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.chat.SharedIn
import com.piyushdoorwar.ahaarly.core.chat.WayIn
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.RemovedLogEntry
import com.piyushdoorwar.ahaarly.ui.components.AppMessage
import com.piyushdoorwar.ahaarly.ui.components.MESSAGE_REMOVAL_MILLIS
import com.piyushdoorwar.ahaarly.core.storage.PhotoStorageFull
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.data.db.recordUsage
import com.piyushdoorwar.ahaarly.core.lookup.WebSearchCard
import com.piyushdoorwar.ahaarly.core.allergen.isPackaged
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.piyushdoorwar.ahaarly.core.time.ChatDay
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.data.db.isDrinkTurnReply
import com.piyushdoorwar.ahaarly.data.db.isReportableAiReply
import com.piyushdoorwar.ahaarly.data.db.isCopiedReply
import com.piyushdoorwar.ahaarly.data.db.isSelectFoodReply
import com.piyushdoorwar.ahaarly.data.db.savedFoodEntry
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.packagedSaveId
import com.piyushdoorwar.ahaarly.data.db.RequestedSave
import com.piyushdoorwar.ahaarly.core.barcode.SaveFromChat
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
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import com.piyushdoorwar.ahaarly.data.db.copyText
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.data.db.attachedEntries
import com.piyushdoorwar.ahaarly.data.db.ownWords
import com.piyushdoorwar.ahaarly.data.db.shownChange
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.StaleProposalEdit
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.data.db.target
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private data class ChoiceAnswer(val text: String, val values: List<String>)

/** MF-18: the open gap editor, or the Update saved food comparison when [existing] is set. */
internal data class CaptureSave(val entryId: String, val actionId: String?, val food: MyFood,
    val existing: FoodReference? = null, val busy: Boolean = false, val error: String? = null)

private const val REVIEW_MATCHES = "Several saved foods match; review them in My Foods"

@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModel(app: Application) : AndroidViewModel(app), DraftActions {
    private val container = (app as AhaarlyApp).container
    private val dao = container.database.dayDao()
    private val healthHelper = DayHealthConnectHelper(dao, container.health)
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
    private val defaultChat = com.piyushdoorwar.ahaarly.core.time.DefaultChatFollow()
    /** Set by the chat screen while a sheet, an editor or dictation is open over it. */
    internal var surfaceOpen = false
    /** NC-04: the chat I last sent or added something in, with that day; messages and cards are read from the phone. */
    private var used: Pair<String, LocalDate>? = null
    private var inBackground = false
    // DC-07a: viewport restoration is scoped to this process/ViewModel, never a cold start.
    internal val viewportSession = RecordIds.new()
    private val _selected = MutableStateFlow(ChatSelection.today(_today.value))
    val selected = _selected.asStateFlow()
    val conversations = dao.conversations().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val foodRepository = MyFoodRepository(container.database)
    private val targetedEdits = com.piyushdoorwar.ahaarly.data.db.TargetedFoodEditRecovery(
        foodRepository, FoodSessionStore(app.filesDir)) { container.settings.values.first().account?.id }
    private val chatActions = ChatActions(dao, container.database.drinkDao())
    val foods = foodRepository.foods
    /** MF-21 */
    val lastLoggedFoods = container.database.dayDao().observeLastLoggedFoods(System.currentTimeMillis() - com.piyushdoorwar.ahaarly.core.model.FoodShelf.RECENT_DAYS * 86_400_000L)
    val barcodeNudgeDismissals = container.settings.values.map { it.dismissedBarcodeNudges }
    internal val savePackagedFoods = container.settings.values.map { it.savePackagedFoods }
    internal val catalogSharePolicy = container.settings.values.map { it.shareCatalogProducts }
    private val shareMutex = Mutex()
    internal fun dismissBarcodeNudge(key: String) {
        viewModelScope.launch { try { container.settings.dismissBarcodeNudge(key) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { showError("Couldn't remember this choice. Try again.") } }
    }
    private val _drafts = MutableStateFlow<Map<String, ChatDraft>>(emptyMap())
    val drafts = _drafts.asStateFlow()
    private val draftsLoaded = MutableStateFlow(false)
    private val draftStore = DraftStore(app.filesDir)
    private val draftWrites = Dispatchers.IO.limitedParallelism(1)

    init {
        // DC-17: bring back unsent drafts, then drop staged photos no draft refers to.
        viewModelScope.launch(draftWrites) {
            val saved = draftStore.load().mapValues { (_, draft) ->
                ChatDraft(draft.text, draft.photos.map(photos::draftPhoto).filter(File::isFile), draft.dictated,
                    draft.remainingPhotos.map(photos::draftPhoto).filter(File::isFile), draft.referenceText, draft.replaces, draft.change)
                    .withoutTypedReference()
            }
            _drafts.value = saved + _drafts.value
            draftsLoaded.value = true
            // The My Foods session (MF-Q11) shares the staging folder; keep its photos too.
            val session = FoodSessionStore(app.filesDir).load()?.photoNames.orEmpty()
            container.sharedInbox.keepWhile { waiting -> photos.pruneDraftPhotos(_drafts.value.values.flatMap { it.allPhotos }.map(File::getName).toSet() + session + waiting) }
        }
    }

    private fun setDrafts(value: Map<String, ChatDraft>) {
        _drafts.value = value
        val snapshot = value.mapValues { (_, draft) -> SavedDraft(draft.text, draft.photos.map(File::getName), draft.dictated, draft.remainingPhotos.map(File::getName), draft.referenceText, draft.replaces, draft.change) }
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
        val fields: com.piyushdoorwar.ahaarly.core.chat.LocalLabelEntry.Editor, val id: String,
        /** NC-19: saving after midnight keeps the day it was opened on. */
        val opened: ZonedDateTime = ZonedDateTime.now())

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

    private suspend fun consumeComposerDraft(chatId: String, expected: ChatDraft) {
        // Called only after durable local turn/review creation, not on a failed preflight.
        // FR-07: the corrected message is stored, so the unanswered one it replaces can go.
        expected.replaces?.let { container.chat.discardUnanswered(chatId, it) }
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
                    editor.evidence, settings, ZonedDateTime.now(), editor.id, editor.opened, editor.draft.text)) {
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
    private val _logIssues = MutableStateFlow<Map<String, LogDifference>>(emptyMap())
    internal val logIssues = _logIssues.asStateFlow()
    private val _orphans = MutableStateFlow<List<OrphanRecord>>(emptyList())
    val orphans = _orphans.asStateFlow()
    /** HC-20: every entry, on any day, that is not in Health Connect. */
    // FL-19: an entry whose Undo is still open is not counted or retried.
    val unsynced = combine(dao.observeUnsynced(), container.sync.waitingForUndo) { rows, waiting -> rows.filter { it.id !in waiting } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var cleanupDay: LocalDate? = null
    private var cleanupSetting: Int? = null

    internal val mealPlans = combine(dao.observeMealPlanActions(), dao.observeMealPlanEntries()) { actions, entries ->
        MealPlanProjection(actions, entries)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    internal val fixedPlan = container.mealPlanStore.plan.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000),
        com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan())

    val content = _selected.flatMapLatest { chat ->
        combine(dao.observeMessages(chat.id), dao.observeChatEntries(chat.id), dao.observeActions(chat.id),
            container.database.drinkDao().observeChat(chat.id)) { messages, entries, actions, drinks ->
            // DH-48: the message flow can arrive before the drink flow; reread so a new turn never reads as removed.
            val linked = drinks.mapNotNullTo(mutableSetOf(), DrinkEntry::proposalMessageId)
            val late = messages.filter { it.isDrinkTurnReply() && it.id !in linked }
                .flatMap { container.database.drinkDao().proposal(it.id) }
            DayContent(chat.id, messages, entries, actions, drinks + late, loaded = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DayContent(_selected.value.id))

    fun linkedDrinks(day: LocalDate) = container.database.drinkDao().observeLinkedOn(day.toString())
    fun linkedDrink(entryId: String) = container.database.drinkDao().observeLinked(entryId)

    fun editTargets(ids: List<String>) = dao.observeEditTargets(ids)
    fun editDrinks(ids: List<String>) = container.database.drinkDao().observeLinkedForEdits(ids)
    suspend fun markChangedProposals(ids: Set<String>) = container.chat.markChangedProposals(ids)

    fun log(day: LocalDate) = combine(dao.observeEntries(day.toString()), container.sync.waitingForUndo) { rows, waiting ->
        rows.filter { it.id !in waiting }
    }
    /** CF-17 */
    internal fun loggedOn(days: List<String>) = if (days.isEmpty()) kotlinx.coroutines.flow.flowOf(emptyList())
        else dao.observeRange(days.min(), days.max()).map { rows -> rows.filter { it.date in days && it.isLogged() } }
    fun starterHistory(day: LocalDate) = dao.observeStarterHistory(day.minusDays(29).toString(), day.toString())

    internal fun fillStarter(chatId: String, text: String): Boolean {
        if (_action.value.busy || _selected.value.id != chatId || _selected.value.daily == null) return false
        val draft = _drafts.value[chatId] ?: ChatDraft()
        if (draft.text.isNotBlank() || draft.allPhotos.isNotEmpty()) return false
        type(text)
        return true
    }
    fun logOrigins(day: LocalDate) = dao.observeLogOrigins(day.toString())

    /** LK-60: proposal message id to the kept meal photo it came from, read from local files only. */
    fun logPhotos(day: LocalDate) = combine(dao.observeLogPhotos(day.toString()), photos.deletions) { rows, _ ->
        rows.mapNotNull { row ->
            val paths = row.image_paths?.let { runCatching { Json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty()
            com.piyushdoorwar.ahaarly.core.look.MealPhoto.keptPhoto(paths) { photos.file(it).isFile }
                ?.let { row.proposal_id to photos.file(it) }
        }.toMap()
    }.flowOn(Dispatchers.IO)
    /** DC-18 */
    internal fun deletePhoto(file: File) {
        viewModelScope.launch { if (!photos.deleteKept(file)) container.messages.show("Couldn't delete the photo. Try again.") }
    }
    fun search(query: String) = dao.searchMessages(query)
    fun openChat(id: String, jump: String? = null, review: String? = null) {
        if (_action.value.busy) return
        // Spec 14: a reopened default chat stays tied to its day.
        _selected.value = ChatSelection(id, ChatDay.ofId(id), jump, review, openRevision = _selected.value.openRevision + 1)
        _action.value = ChatAction()
        viewModelScope.launch { dao.touchConversation(id, System.currentTimeMillis()) }
    }

    /** MN-05: a day's own chat, or an empty one that is saved only once something is sent or logged. */
    fun openDay(day: LocalDate) {
        if (day > actualToday()) return
        openChat(ChatDay.id(day))
    }

    fun clearReviewRequest() { _selected.value = _selected.value.copy(openReview = null) }

    fun clearJump() { _selected.value = _selected.value.copy(jump = null) }

    fun newChat() {
        if (_action.value.busy) return
        _selected.value = ChatSelection(RecordIds.new(), openRevision = _selected.value.openRevision + 1)
        _action.value = ChatAction()
    }

    /** DH-45: a water reminder tap waits here until today's chat is showing. */
    private val _wayIn = MutableStateFlow<WayIn?>(null)
    internal val wayIn = _wayIn.asStateFlow()
    fun requestAddWater() { _wayIn.value = WayIn.ADD_WATER }
    /** NV-18 */
    internal fun requestWayIn(way: WayIn) { _wayIn.value = way }
    internal fun consumeWayIn() { _wayIn.value = null }

    /** DC-19: not before the saved drafts are back, because the shared items join them. */
    internal val shareWaiting = combine(container.sharedInbox.waiting, draftsLoaded) { waiting, loaded -> waiting && loaded }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** DC-19: joins the draft that is already there; nothing is sent. */
    internal fun takeShare() {
        val waiting = container.sharedInbox.take()
        if (waiting.isEmpty()) return
        val id = _selected.value.id
        val files = waiting.flatMap { it.photos }
        val slots = (PhotoPolicy.MAX_ATTACHMENTS - (_drafts.value[id]?.allPhotos?.size ?: 0)).coerceAtLeast(0)
        updateDraft(id) { draft -> draft.copy(text = waiting.fold(draft.text) { text, item -> SharedIn.text(text, item.text) }, photos = draft.photos + files.take(slots)) }
        files.drop(slots).forEach(File::delete)
        when {
            waiting.any { it.leftOut } || files.size > slots -> container.messages.show(SharedIn.TOO_MANY)
            waiting.any { it.unreadable } -> container.messages.show(SharedIn.UNREADABLE)
        }
    }

    fun openToday() {
        if (_action.value.busy) return
        _today.value = actualToday()
        _selected.value = ChatSelection.today(_today.value).copy(openRevision = _selected.value.openRevision + 1)
        _action.value = ChatAction()
    }

    /**
     * NC-15: today's chat, with the unsent text and photos when it has none of its own. A draft that changes
     * a logged entry or corrects a message of this chat stays here.
     */
    internal fun goToToday() {
        if (_action.value.busy) return
        val from = _selected.value.id
        openToday()
        draftsMovedTo(_drafts.value, from, _selected.value.id)?.let(::setDrafts)
    }

    /** NC-17: a card of yesterday's chat that I neither saved nor discarded. */
    internal data class UnsavedCard(val day: LocalDate, val messageId: String)
    internal val unsavedYesterday = _today.flatMapLatest { today ->
        val day = today.minusDays(1)
        dao.observeUnsavedCard(ChatDay.id(day)).map { id -> id?.let { UnsavedCard(day, it) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    internal fun openUnsaved(card: UnsavedCard) = openChat(ChatDay.id(card.day), jump = card.messageId, review = card.messageId)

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

    /** LK-102: whether Delete chat may remove this chat (no saved food or drinks from it). */
    fun chatDeletable(id: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(runCatching { container.chat.chatDeletable(id) }.getOrDefault(false))
        }
    }

    /** LK-102: delete a chat; reports null when done or a reason. The open chat moves to today. */
    fun deleteChat(id: String, onComplete: (String?) -> Unit) {
        if (_action.value.busy) { onComplete(CHAT_DELETE_BUSY); return }
        viewModelScope.launch {
            val error = try {
                if (container.chat.deleteChat(id)) null else CHAT_HAS_SAVED_ITEMS
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CHAT_DELETE_FAILED
            }
            if (error == null) {
                _drafts.value[id]?.allPhotos?.forEach(File::delete)
                if (id in _drafts.value) setDrafts(_drafts.value - id)
                if (_selected.value.id == id) openToday()
            }
            onComplete(error)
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
        val previous = _today.value
        _today.value = actual
        val returned = inBackground
        inBackground = false
        followToday(previous, actual, returned)
        viewModelScope.launch {
            val days = container.settings.values.first().photoDays
            if (actual != cleanupDay || days != cleanupSetting) {
                photos.prune(actual, days)
                // QR-14: once a day.
                container.database.dayDao().deleteUsageBefore(usageKeptFrom(actual).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
                cleanupDay = actual
                cleanupSetting = days
            }
        }
    }

    /** NC-04, QR-01: at midnight an open day chat gives way to the new one, unless I am busy in it or have used it since. */
    private fun followToday(previous: LocalDate, today: LocalDate, returned: Boolean) {
        val open = _selected.value
        if (!defaultChat.waits(previous, today, open.daily, open.openRevision)) return
        viewModelScope.launch {
            val since = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val usedSince = used == open.id to today || dao.usedSince(open.id, since)
            val now = _selected.value
            if (now.id != open.id || now.openRevision != open.openRevision) return@launch
            if (defaultChat.moves(open.openRevision, idle(open.id), usedSince, returned)) openToday()
        }
    }

    private fun idle(chat: String): Boolean {
        val draft = _drafts.value[chat]
        return !_action.value.busy && !surfaceOpen && draftsLoaded.value &&
            (draft == null || !draft.holdsSomething && draft.referenceText.isBlank() && draft.change == null)
    }

    private fun markUsed() { used = _selected.value.id to actualToday() }

    /** NC-04: the app left the screen, so a chat I was only using gives way the next time I come back. */
    internal fun leftScreen() { inBackground = true }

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
            try {
                val snapshot = healthHelper.loadDaySnapshot(date, actualToday(), zone) ?: return@launch
                if (visibleDay != date) return@launch
                _orphans.value = snapshot.orphans
                _logIssues.value = snapshot.logIssues
                _otherNutrition.value = snapshot.otherNutrition
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _otherNutrition.value = emptyList()
                _logIssues.value = emptyMap()
            }
        }
    }

    override fun type(text: String) = updateDraft(_selected.value.id) { it.copy(text = text) }

    /** FU-03, FU-08: attaches the entries; the text and photos in the composer stay. */
    internal fun changeFromCard(ids: List<String>, names: List<String>) {
        if (_action.value.busy || ids.isEmpty()) return
        updateDraft(_selected.value.id) { it.copy(change = ChangeReply(ids, names)) }
    }

    override fun removeChange() {
        if (_drafts.value[_selected.value.id]?.change != null) updateDraft(_selected.value.id) { it.copy(change = null) }
    }

    internal fun logAgain(foodIds: List<String>, drinkIds: List<String> = emptyList()) {
        val chat = _selected.value
        runAction {
            if (!container.chat.logAgain(chat.id, chat.daily, foodIds, drinkIds, ZonedDateTime.now()))
                showError("A logged item is no longer available. Choose it again.")
        }
    }

    /** FL-20, FL-21: one entry or a whole meal of any day again, in today's chat and dated now, with its review open. No AI request. */
    internal fun logAgainToday(foodIds: List<String>, onReady: () -> Unit) {
        runAction(status = "Adding to today's chat…") {
            val now = ZonedDateTime.now()
            _today.value = actualToday()
            val target = ChatSelection.today(_today.value)
            val message = container.chat.logAgainMessage(target.id, target.daily, foodIds, emptyList(), now)
                ?: return@runAction showError(if (foodIds.size == 1) "This entry is no longer available." else "One of these entries is no longer available.")
            _selected.value = target.copy(jump = message, openReview = message, openRevision = _selected.value.openRevision + 1)
            onReady()
        }
    }

    /** LT-12a: the barcode for a web-found food that is waiting to be saved. */
    internal fun attachWebBarcode(entryId: String, code: String, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            done(try { container.packaged.attachBarcode(entryId, code) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { false })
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

    /** CF-20: Select food posts a local chat turn; its card is the review and has its own Save. */
    internal fun chooseFood(ref: FoodReference, chosenAt: ZonedDateTime, opened: ZonedDateTime) {
        val chat = _selected.value
        viewModelScope.launch {
            // The picker has closed, so the choice waits for other work instead of being dropped.
            while (_action.value.busy) _action.first { !it.busy }
            runAction(status = "Adding to chat…") {
                container.chat.chooseSavedFood(chat.id, chat.daily, ref, container.settings.values.first(), chosenAt, opened)
            }
        }
    }

    /** CF-22: an amount chip on a Select food card. */
    internal fun setChosenScale(row: FoodEntry, scale: Double) =
        mutateProposal(ProposalEditOperation.APPLY, {}, { showError(it.message) }, changingAmount = true) {
            container.drinks.setChosenScale(row, scale, System.currentTimeMillis())
        }

    override fun appendDictation(draftId: String, transcript: String) {
        updateDraft(draftId) { draft ->
            val separator = if (draft.text.isNotEmpty() && !draft.text.last().isWhitespace()) " " else ""
            draft.copy(text = com.piyushdoorwar.ahaarly.core.text.TextLimit.cut(draft.text + separator + transcript, com.piyushdoorwar.ahaarly.core.text.TextLimit.CHAT), dictated = true)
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

    override fun stopReply() = endReply(ReplyFailure.STOPPED)

    /** SR-02, CL-26: the same path for my Stop and for the turn limit; never once a commit has begun. */
    private fun endReply(reason: String) {
        var shouldCancel = false
        _action.update { current ->
            if (!current.canStopReply) current
            else {
                shouldCancel = true
                current.stoppingReply(reason)
            }
        }
        if (shouldCancel) actionJob?.cancel()
    }

    override fun send() = send(turnId = null, choice = null)

    override fun sendWithoutPhoto() {
        if (_action.value.busy) return
        updateDraft(_selected.value.id) { it.copy(photos = emptyList()) }
        send()
    }

    fun retryReply(id: String) = send(turnId = id, choice = null)

    /** FU-07, FR-07: my message goes back to the composer, with the photos the phone still keeps. */
    internal fun editMessage(id: String, done: () -> Unit) {
        val chatId = _selected.value.id
        if (_action.value.busy) return
        viewModelScope.launch {
            val message = dao.message(id)?.takeIf { it.chat_id == chatId && it.role == "user" } ?: return@launch
            // FU-11: the strip comes back for what is still logged.
            val attached = message.shownChange()?.let { dao.attachedEntries(it.ids) }.orEmpty()
            val change = attached.takeIf { it.isNotEmpty() }?.let { rows -> ChangeReply(rows.map(FoodEntry::id), rows.map(FoodEntry::name)) }
            val copies = try {
                photos.stageRetained(message.imagePaths())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showError("Couldn't copy the photos of this message. Try again.")
                return@launch
            }
            if (_action.value.busy || _selected.value.id != chatId) {
                copies.forEach(File::delete)
                return@launch
            }
            dismissLabelEditor()
            dismissProductPhotoSelection()
            val replaced = _drafts.value[chatId]
            setDrafts(_drafts.value + (chatId to editedDraft(message.ownWords(), copies, id.takeIf { message.awaiting_reply }, change)))
            replaced?.allPhotos?.forEach(File::delete)
            done()
        }
    }

    fun discardReply(id: String) {
        val chatId = _selected.value.id
        runAction { container.chat.discardUnanswered(chatId, id) }
    }

    /** LT-12, LT-16: Search runs the one search, then the result goes back to Claude. The card stays on a failure. */
    fun searchWeb(row: ChatActionRow) {
        if (_action.value.busy) return
        _action.value = ChatAction(busy = true, status = "Searching the web…")
        viewModelScope.launch {
            val card = runCatching { Json.decodeFromString<WebSearchCard>(row.payload) }.getOrNull()
            val session = container.sessions.useSaved()
            val failed = if (card == null) "This search is no longer available." else if (session == null) "Sign in again to search the web." else try {
                val route = ModelRouting.chat(newPhotos = false)
                val result = container.claude.searchWeb(session, route, card.query, dao.recordUsage("chat_web_search", route))
                dao.updateActionPayload(row.id, "ready", Json.encodeToString(card.copy(result = result)))
                dao.transitionAction(row.id, "ready", "done")
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = claudeFailure(e)
                failure.httpStatus?.let { container.reportUnauthorizedSession(it, session) }
                if (ReplyFailure.needsCredits(failure.reason)) container.requestInsufficientCreditsPrompt()
                // LT-16: hosted AI's own limits keep their wording; the card stays for another try.
                if (ReplyFailure.isHostedLimit(failure.reason)) ReplyFailure.message(failure.reason)
                else "Couldn't search the web. Check your connection and try again."
            } finally {
                container.requestCreditsRefresh()
            }
            _action.value = ChatAction(error = failed)
            if (failed == null) send(turnId = null, choice = ChoiceAnswer("Search the web", emptyList()))
        }
    }

    fun declineWeb(row: ChatActionRow) {
        if (_action.value.busy) return
        viewModelScope.launch {
            dao.transitionAction(row.id, "ready", "dismissed")
            send(turnId = null, choice = ChoiceAnswer("Not now", emptyList()))
        }
    }

    /** SK-44: a choice card answer is sent as a normal message with the chosen labels. */
    fun answerChoice(labels: List<String>, values: List<String>) {
        if (labels.isEmpty() || values.isEmpty()) return
        send(turnId = null, choice = ChoiceAnswer(labels.joinToString(", "), values))
    }

    private fun send(turnId: String?, choice: ChoiceAnswer?) {
        if (_action.value.busy) return
        dismissLabelEditor()
        dismissProductPhotoSelection()
        val chat = _selected.value
        val draft = choice?.let { ChatDraft(text = it.text) } ?: (_drafts.value[chat.id] ?: ChatDraft())
        if (turnId == null && draft.text.isBlank() && draft.photos.isEmpty()) return
        markUsed()
        val pending = if (turnId == null) PendingSend(RecordIds.new(), chat.id, draft, choice == null) else null
        runAction(sending = true, pendingSend = pending) {
            if (turnId != null && dao.message(turnId)?.let { it.chat_id == chat.id && it.awaiting_reply && ReplyFailure.canRetry(it.reply_failure) } != true) {
                return@runAction
            }
            // FU-10: the strip already says why; nothing is sent.
            if (turnId == null && draft.change != null && dao.attachedEntries(draft.change.ids).isEmpty()) return@runAction
            val settings = container.settings.values.first()
            val now = ZonedDateTime.now()
            // QE-08: with an attached entry "2 roti" means "make it 2 roti", so no local rule reads it.
            val local = turnId == null && choice == null && draft.change == null
            val quick = if (local && draft.photos.isEmpty())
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
            if (local && singleLabel != null) {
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
            if (local && localHint != null) {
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
                requireNotNull(pending).id, labelReads = labelReads, change = draft.change)
            _action.value = _action.value.copy(turnId = requestId)
            if (turnId == null) {
                val inputMode = when {
                    draft.photos.isNotEmpty() && draft.dictated -> "photo_and_dictation"
                    draft.photos.isNotEmpty() -> "with_photo"
                    draft.dictated -> "with_dictation"
                    else -> "text_only"
                }
                container.telemetry.recordFeature("chat_message_sent", "day_chat", detail = inputMode)
                if (choice == null) consumeComposerDraft(chat.id, draft)
            }
            val patience = viewModelScope.launch {
                com.piyushdoorwar.ahaarly.core.chat.ReplyPatience.watch(_action.map { it.turnId == requestId && it.waitingQuietly },
                    onSlow = { _action.update { if (it.turnId == requestId) it.copy(slow = true) else it } },
                    onTurnLimit = { if (_action.value.turnId == requestId) endReply(ClaudeErrorReason.INTERRUPTED) })
            }
            var stalledPartial: String? = null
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
                failure.httpStatus?.let { container.reportUnauthorizedSession(it, sessionToken) }
                container.telemetry.recordClaudeError("day_chat", e, failure)
                if (ReplyFailure.showsDetail(failure.reason)) _failureDetails.update { it + (requestId to claudeError(e)) }
                if (com.piyushdoorwar.ahaarly.claude.stalledReply(e)) stalledPartial = _action.value.replyText
                failure.reason
            } finally {
                patience.cancel()
                container.requestCreditsRefresh()
            }
            if (error == null) _failureDetails.update { it - requestId }
            if (error != null) {
                // CL-26: a reply that went silent keeps the text it had already shown (SR-02).
                val partial = stalledPartial
                if (partial != null) container.chat.stopTurn(requestId, partial, error)
                else {
                    // Text from an attempt I stopped earlier does not belong to this failure.
                    dao.clearStoppedReply(requestId)
                    dao.failReply(requestId, error)
                }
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
            if (original.edit_snapshot == null && original.proposal_message_id?.let { dao.message(it) }?.isSelectFoodReply() == true) {
                val food = original.my_food_id?.let { id -> foodRepository.snapshot().firstOrNull { it.id == id } }?.food
                container.drinks.editChosenFood(original, row, changedNutrients, food?.takeIf { it.issues().isEmpty() }, System.currentTimeMillis())
                return@mutateProposal
            }
            container.drinks.editProposalFood(original, row) {
                container.packaged.editReview(original, row, changedNutrients)
                dao.updateEntries(listOf(row.copy(updated_at = System.currentTimeMillis())))
            }
            original.proposal_message_id?.let { dao.message(it) }?.takeIf { it.ai_model != null }?.let {
                container.telemetry.recordReview("user_edited", it.prompt_version, it.ai_model,
                    editBucket = com.piyushdoorwar.ahaarly.core.telemetry.calorieEditBucket(original.kcal, row.kcal))
            }
        }

    /** CF-15: every new row of the card in one transaction, or none; times and values stay. */
    internal fun changeMeal(rows: List<FoodEntry>, meal: com.piyushdoorwar.ahaarly.core.model.MealType) {
        if (rows.all { it.meal_type == meal.key }) return
        mutateProposal(ProposalEditOperation.APPLY, {}, { showError(it.message) }) {
            container.drinks.changeProposalMeal(rows, meal.key, System.currentTimeMillis())
            rows.first().proposal_message_id?.let { dao.message(it) }?.takeIf { it.ai_model != null }?.let {
                container.telemetry.recordReview("user_edited", it.prompt_version, it.ai_model)
            }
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
            dao.clearCardState(messageId)
            container.database.drinkDao().discard(messageId)
            // LK-101: an estimate discarded whole keeps its "Discarded" line.
            if (hadProposal && dao.proposalEntries(messageId).isEmpty() && container.database.drinkDao().proposal(messageId).isEmpty())
                dao.resolveProposal(messageId, "user_discarded")
        }
        if (hadProposal && origin?.ai_model != null) container.telemetry.recordReview("discarded", origin.prompt_version, origin.ai_model, proposalId = messageId)
    }

    /** LK-101: a committed discard is not dropped while other work runs; it follows that work. */
    fun discardWhenIdle(messageId: String) {
        viewModelScope.launch {
            while (_action.value.busy) _action.first { !it.busy }
            discard(messageId)
        }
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
                        val decision = catalogShareDecision(settings.shareCatalogProducts, pending?.owner, owner)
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
                        // PK-18 update path: a row stored while the removed note was unanswered is sent now.
                        if (row.state == "consent" && dao.transitionAction(row.id, "consent", "ready") != 1) continue
                        CatalogDraftWorker.enqueueTracked(getApplication(), pending.owner, pending.draft, row.id, createdAt)
                        dao.transitionAction(row.id, "ready", "queued")
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { showError("Food saved. Sharing couldn't be queued; reopen the chat to retry.") }
            }
        }
    }

    internal fun editDrink(original: DrinkEntry, edited: DrinkEntry, onSaved: () -> Unit,
        onFailed: (ProposalEditFailure) -> Unit) = mutateProposal(ProposalEditOperation.APPLY, onSaved, onFailed) {
        container.drinks.updateProposalDrink(original, edited)
        original.proposalMessageId?.let { dao.message(it) }?.takeIf { it.ai_model != null }?.let {
            container.telemetry.recordReview("user_edited", it.prompt_version, it.ai_model)
        }
    }
    /** DH-36: the Count in hydration switch turned On for a food whose saved attribute is Not set (DH-39). */
    internal fun addFluid(food: FoodEntry, volumeMl: Double, onFailed: (ProposalEditFailure) -> Unit = {}) =
        mutateProposal(ProposalEditOperation.APPLY, {}, onFailed) { container.drinks.addProposalFluid(food, volumeMl) }

    /** DH-39: Remember for this food sets the saved attribute On after the review saved. */
    internal fun rememberFluid(myFoodIds: Collection<String>) {
        viewModelScope.launch {
            val repo = foodRepository
            repo.snapshot().filter { it.id in myFoodIds && it.food.counts_in_hydration == null }.forEach {
                runCatching { repo.save(it.food.copy(counts_in_hydration = true), it.id) }
            }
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
        onFailed: (ProposalEditFailure) -> Unit, changingAmount: Boolean = false, mutate: suspend () -> Unit) {
        if (_action.value.busy) { onFailed(ProposalEditFailure("Another action is in progress. Try again.")); return }
        runAction(status = operation.progress, changingAmount = changingAmount) {
            try {
                mutate()
            } catch (e: CancellationException) {
                onFailed(ProposalEditFailure("Action interrupted. Reopen the proposal to check its current state.", stale = true))
                throw e
            } catch (_: StaleProposalEdit) {
                onFailed(ProposalEditFailure("This proposal has changed. Cancel and reopen the current item.", stale = true))
                return@runAction
            } catch (e: Exception) {
                onFailed(ProposalEditFailure(StorageSpace.saveFailure(e, operation.failure)))
                return@runAction
            }
            onSaved()
        }
    }

    internal fun approve(entries: List<FoodEntry>, drinkRows: List<DrinkEntry>, linked: List<DrinkEntry>,
        saveFood: MyFood? = null,
        catalogDraft: com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission? = null,
        cardMessageId: String? = null,
        onLocalSaved: () -> Unit = {}) {
        val chat = _selected.value.id
        markUsed()
        runAction(status = "Saving on this device…", cardMessageId = cardMessageId) {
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
                    if (owner != null && catalogShareDecision(settings.shareCatalogProducts,
                            owner, owner) == CatalogShareDecision.READY) {
                        CatalogDraftWorker.enqueue(getApplication(), owner, catalogDraft)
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
                if (owner != null && catalogShareDecision(settings.shareCatalogProducts,
                        owner, owner) == CatalogShareDecision.READY) {
                    CatalogDraftWorker.enqueue(getApplication(), owner, catalogDraft)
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

    private val _logRetry = MutableStateFlow<FoodLogRetryFeedback?>(null)
    internal val logRetry = _logRetry.asStateFlow()

    /** FL-19, UC-24: no question; the entry leaves at once and the message bar carries Undo. */
    internal fun removeFromLog(entry: FoodEntry, linked: DrinkEntry?) = runAction(status = "Removing on this device…") {
        var removed: RemovedLogEntry? = null
        executeLogRemoval({ container.messages.show(it) }) { removed = container.sync.removeLocally(entry, linked) }
        removed?.let { offerUndo(listOf(it), FOOD_LOG_WAIT, "Removed ${it.original.name} from your log and Health Connect", MESSAGE_REMOVAL_MILLIS) }
    }

    /** HC-21: the entry takes the reviewed values from Health Connect. They are read again first; nothing is written there. */
    internal fun useHealthValues(day: LocalDate, original: FoodEntry, reviewed: FoodEntry, seen: LogDifference, onSaved: () -> Unit) =
        runAction(status = "Checking Health Connect…") {
            val now = healthHelper.loadDaySnapshot(day, actualToday(), ZoneId.systemDefault())?.logIssues?.get(original.id)
            if (now != seen || !container.sync.adoptHealthValues(original, reviewed)) {
                refreshOtherNutrition(day)
                return@runAction showError("This entry changed again. Close this and look at the new values.")
            }
            onSaved()
            refreshOtherNutrition(day)
        }

    /** FL-20: a whole meal, all or nothing on the phone, with one Undo for all of it. */
    internal fun removeMeal(meal: com.piyushdoorwar.ahaarly.core.model.MealType, entries: List<Pair<FoodEntry, DrinkEntry?>>) =
        runAction(status = "Removing on this device…") {
            var removed = emptyList<RemovedLogEntry>()
            executeLogRemoval({ container.messages.show(it) }) { removed = container.sync.removeLocally(entries) }
            if (removed.isNotEmpty()) offerUndo(removed, FOOD_LOG_WAIT,
                com.piyushdoorwar.ahaarly.data.db.MealMove.removedText(removed.map { it.original }, meal), MESSAGE_REMOVAL_MILLIS)
        }

    /** FL-20: the reviewed move, in place: same entries, higher version, linked drinks with them. */
    internal fun moveMeal(edits: List<com.piyushdoorwar.ahaarly.data.db.ReviewedFoodEdit>, onLocalSaved: () -> Unit) =
        runAction(status = "Saving on this device…") {
            try {
                container.sync.approveMove(edits, ZoneId.systemDefault(), ::canRead) {
                    _action.value = _action.value.copy(status = "Syncing…")
                    onLocalSaved()
                }
            } catch (_: com.piyushdoorwar.ahaarly.data.db.StaleFoodEdit) {
                return@runAction showError("One of these entries changed. Close this and try again.")
            }
            visibleDay?.let(::refreshOtherNutrition)
        }

    /** FL-19: nothing goes to Health Connect until the message's time is over; Undo only changes the phone. */
    private fun offerUndo(removed: List<RemovedLogEntry>, screen: String, text: String, millis: Int? = null, actionId: String? = null,
        onUndone: suspend () -> Unit = {}, onFinished: suspend (String?) -> Unit = {}) {
        val refresh = { viewModelScope.launch { visibleDay?.let(::refreshOtherNutrition) }; Unit }
        container.messages.show(AppMessage(text, "Undo", screen, inPlace = actionId, millis = millis,
            onAction = {
                container.launch {
                    if (container.sync.undoRemoval(removed)) onUndone()
                    else container.messages.show(if (removed.size == 1) "Couldn't undo. This entry changed." else "Couldn't undo. One of these entries changed.")
                    refresh()
                }
            },
            onEnd = {
                container.launch {
                    onFinished(removed.map { container.sync.finishRemoval(it) }.firstOrNull { it != null })
                    refresh()
                }
            }))
    }

    /** SK-20: a removal asked for in chat. Its row says Removed and carries the Undo. */
    fun removeLogged(reviewed: FoodEntry, actionId: String? = null, linked: DrinkEntry? = null) = runAction(status = "Removing on this device…") {
        val generation = container.telemetry.actionLearningGeneration()
        if (actionId != null && reviewed.isLogged()) {
            val removed = container.sync.removeLocally(reviewed, linked)
            val row = dao.action(actionId)
            val resolved = resolveAction(actionId, "confirmed")
            if (removed != null) offerUndo(listOf(removed), CHAT_WAIT, "Removed ${removed.original.name}", actionId = actionId,
                onUndone = { dao.transitionAction(actionId, "confirmed", "offered") },
                onFinished = { error -> if (error == null && resolved && row != null) recordExecutedAiAction(row, generation) })
            return@runAction
        }
        val error = container.sync.delete(reviewed, linked)
        if (error == null && actionId != null) {
            val row = dao.action(actionId)
            if (resolveAction(actionId, "confirmed") && row != null) recordExecutedAiAction(row, generation)
        }
        if (error != null) showError(error)
        visibleDay?.let(::refreshOtherNutrition)
    }

    /** SK-68: null once the drink is gone or waits for its removal. */
    internal suspend fun loggedDrink(id: String): DrinkEntry? = container.database.drinkDao().entry(id)?.takeIf(DrinkEntry::isLoggedDrink)

    /** SK-68: the editor saved; closing it instead goes through [dismissFoodReview]. */
    internal fun drinkCorrected(row: ChatActionRow) {
        viewModelScope.launch {
            val generation = container.telemetry.actionLearningGeneration()
            if (resolveAction(row.id, "confirmed")) recordExecutedAiAction(row, generation)
        }
    }

    internal fun drinkCorrectionClosed(row: ChatActionRow) {
        viewModelScope.launch { dismissFoodReview(row) }
    }

    /** SK-68: a drink removed from chat waits with Undo exactly as DH-51 and FL-19 do. */
    internal fun removeLoggedDrink(reviewed: DrinkEntry, actionId: String) = runAction(status = "Removing on this device…") {
        val generation = container.telemetry.actionLearningGeneration()
        val removed = container.drinks.removeLocally(reviewed)
        if (removed == null) {
            showError("This drink changed. Check it before removing it.")
            return@runAction
        }
        val row = dao.action(actionId)
        val resolved = resolveAction(actionId, "confirmed")
        container.messages.show(AppMessage("Deleted ${reviewed.target().item}", "Undo", CHAT_WAIT, inPlace = actionId,
            onAction = {
                container.launch {
                    if (container.drinks.undoRemoval(removed)) dao.transitionAction(actionId, "confirmed", "offered")
                    else container.messages.show("Couldn't undo. This drink changed.")
                }
            },
            onEnd = {
                container.launch {
                    container.drinks.finishRemoval(removed)
                    if (resolved && row != null) recordExecutedAiAction(row, generation)
                }
            }))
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

    private suspend fun readOrphanForRecovery(attempt: OrphanRecoveryAttempt): OrphanRecord =
        healthHelper.readOrphanForRecovery(attempt, ::canRead)

    suspend fun entry(id: String) = dao.entry(id)

    private val _captureSave = MutableStateFlow<CaptureSave?>(null)
    internal val captureSave: StateFlow<CaptureSave?> = _captureSave
    private var openingCapture = false

    /**
     * MF-12/MF-18: Save to My Foods for one item. A label the chat already read opens the gap
     * editor from the stored capture; anything else goes to [assistant], the My Foods session.
     */
    internal fun saveToMyFoods(entryId: String, actionId: String?, assistant: () -> Unit) {
        if (openingCapture || _captureSave.value != null) return
        openingCapture = true
        viewModelScope.launch {
            try {
                val offer = container.packaged.offer(entryId)
                when (offer.route) {
                    SaveFromChat.ASSISTANT -> assistant()
                    SaveFromChat.GAP_EDITOR -> _captureSave.value = CaptureSave(entryId, actionId, requireNotNull(offer.food))
                    SaveFromChat.UPDATE_SAVED -> _captureSave.value =
                        CaptureSave(entryId, actionId, requireNotNull(offer.food), offer.existing)
                    SaveFromChat.ALREADY_SAVED -> {
                        container.packaged.finishRequest(actionId)
                        notice("Already in My Foods")
                    }
                    SaveFromChat.REVIEW_MATCHES -> notice(REVIEW_MATCHES)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice("Couldn't open this food in My Foods. Try again.")
            } finally {
                openingCapture = false
            }
        }
    }

    internal fun closeCaptureSave() {
        if (_captureSave.value?.busy != true) _captureSave.value = null
    }

    internal fun saveCapture(food: MyFood) {
        val open = _captureSave.value?.takeUnless { it.busy } ?: return
        _captureSave.value = open.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val existing = open.existing
                if (existing != null) {
                    val result = container.telemetry.observeSavedFoodEdit { targetedEdits.card(existing, food) }
                    if (result == com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT) {
                        _captureSave.value = open.copy(error = "Couldn't save the change. The saved food may have changed. Close and try again.")
                        return@launch
                    }
                    if (result == com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.COMMITTED)
                        container.savedFoodFeedback.committed(edit = true)
                    container.packaged.finishRequest(open.actionId)
                    _captureSave.value = null
                    return@launch
                }
                when (container.packaged.saveRequested(open.entryId, food, open.actionId)) {
                    RequestedSave.CREATED -> {
                        container.savedFoodFeedback.committed()
                        _captureSave.value = null
                        flushPackagedShares()
                    }
                    RequestedSave.MATCHED -> {
                        _captureSave.value = null
                        notice("Already in My Foods")
                        flushPackagedShares()
                    }
                    RequestedSave.DIFFERENT -> {
                        // PK-09: go on to the Update saved food comparison.
                        val offer = container.packaged.offer(open.entryId)
                        _captureSave.value = offer.existing?.let {
                            CaptureSave(open.entryId, open.actionId, requireNotNull(offer.food), it)
                        }
                    }
                    RequestedSave.AMBIGUOUS -> _captureSave.value = open.copy(error = REVIEW_MATCHES)
                    RequestedSave.REJECTED -> _captureSave.value = open.copy(
                        error = "Complete the brand, pack size and nutrition before saving, or reopen the item.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _captureSave.value = open.copy(error = StorageSpace.saveFailure(e, "Couldn't save on this device. Try again."))
            }
        }
    }

    private fun notice(text: String) = container.messages.show(text)

    suspend fun offerAction(row: ChatActionRow) = dao.transitionAction(row.id, "ready", "offered") == 1

    suspend fun markLogShown(row: ChatActionRow) = dao.transitionAction(row.id, "ready", "shown")

    fun dismissAction(id: String) = viewModelScope.launch { resolveAction(id, "dismissed") }

    /** LK-24/26: the card waits for the actual transition and never dismisses another offer. */
    internal suspend fun dismissFoodReview(reviewed: ChatActionRow): Boolean {
        val chatId = _selected.value.id
        val row = dao.action(reviewed.id) ?: return false
        val message = dao.message(row.message_id) ?: return false
        if (row.message_id != reviewed.message_id || row.type != reviewed.type ||
            row.type !in setOf("save_food", "suggest_food", "delete_entry", "edit_drink") ||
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
                container.messages.show("Saved food already matches.")
                onSaved()
            }
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT ->
                showError("Couldn't save the change. Open the food's card again before editing.")
        }
    }

    internal fun saveEquivalent(ref: FoodReference, food: MyFood, measure: ServingMeasure, onSaved: () -> Unit) = runAction(status = "Saving on this device…") {
        when (container.telemetry.observeSavedFoodEdit { targetedEdits.equivalent(ref, food, measure) }) {
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.COMMITTED -> {
                container.savedFoodFeedback.committed(edit = true)
                onSaved()
            }
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.ALREADY_MATCHES -> {
                container.messages.show("Saved food already matches.")
                onSaved()
            }
            com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT ->
                showError("Couldn't use this food. It may have changed. Open it again to review.")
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

    fun manualEntry(
        food: MyFood, savedId: String?, day: LocalDate, amount: Double, unit: String, meal: MealType, time: LocalTime?,
        opened: ZonedDateTime = ZonedDateTime.now(),
    ): FoodEntry? = savedFoodEntry(food, savedId, day, amount, unit, meal, time, ChatDay.filedAt(day, opened, ZonedDateTime.now()))

    private fun runAction(sending: Boolean = false, status: String? = null, pendingSend: PendingSend? = null,
        keepLogRetry: Boolean = false, planActionId: String? = null, planMealIndex: Int? = null,
        planGenerationChatId: String? = null, preferenceActionId: String? = null,
        preferenceDismissing: Boolean = false, cardMessageId: String? = null, changingAmount: Boolean = false, block: suspend () -> Unit) {
        if (_action.value.busy) return
        if (!keepLogRetry) _logRetry.value = null
        _action.value = ChatAction(busy = true, sending = sending, status = status ?: if (sending) null else "Working…",
            pendingSend = pendingSend, planActionId = planActionId, planMealIndex = planMealIndex,
            planGenerationChatId = planGenerationChatId, preferenceActionId = preferenceActionId,
            preferenceDismissing = preferenceDismissing, cardMessageId = cardMessageId, changingAmount = changingAmount)
        actionJob = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                val stopped = _action.value
                if (stopped.turnId != null && stopped.stoppedPartial != null) {
                    withContext(NonCancellable) {
                        try {
                            container.chat.stopTurn(stopped.turnId, stopped.stoppedPartial, stopped.stopReason)
                        } catch (failure: Exception) {
                            _action.value = ChatAction(error = "Couldn't save the stopped reply. You can retry or discard the message.")
                        }
                    }
                }
                throw e
            } catch (e: Exception) {
                _action.value = ChatAction(photoNotStored = e is PhotoStorageFull, error = if (preferenceActionId == null)
                        StorageSpace.saveFailure(e, "Couldn't complete that action. Try again.")
                    else if (preferenceDismissing) "Couldn't confirm dismissal. Check this suggestion before trying again."
                    else "Check Foods I avoid in Profile before trying again.")
            } finally {
                if (_action.value.busy) _action.value = ChatAction()
                else if (_action.value.error != null) {
                    _action.value = _action.value.copy(planActionId = planActionId, planMealIndex = planMealIndex,
                        planGenerationChatId = planGenerationChatId, preferenceActionId = preferenceActionId,
                        preferenceDismissing = preferenceDismissing, cardMessageId = cardMessageId)
                }
            }
        }
    }

    private fun updateDraft(id: String, change: (ChatDraft) -> ChatDraft) {
        setDrafts(_drafts.value + (id to change(_drafts.value[id] ?: ChatDraft()).keepingReplaced()))
    }

    private fun actualToday(): LocalDate = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
}

/** FL-19: the screens whose closing ends a removal's Undo. */
internal const val FOOD_LOG_WAIT = "food_log"
internal const val CHAT_WAIT = "day_chat"

/** QR-14: usage rows are kept for 13 months. */
internal fun usageKeptFrom(today: LocalDate): LocalDate = today.minusMonths(13)
