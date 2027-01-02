package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.ui.components.AppMessage
import com.piyushdoorwar.ahaarly.core.storage.PhotoStorageFull
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSave
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveState
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveResult
import com.piyushdoorwar.ahaarly.data.prefs.SavedFoodTurn
import com.piyushdoorwar.ahaarly.data.prefs.SavedFoodSession
import com.piyushdoorwar.ahaarly.data.prefs.FoodSessionStore
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.SkillLimits
import com.piyushdoorwar.ahaarly.core.chat.SkillRejected
import com.piyushdoorwar.ahaarly.core.chat.validateSavedUpdate
import com.piyushdoorwar.ahaarly.core.chat.requireValid
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.data.images.CameraTarget
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.ScanFirstCapture
import com.piyushdoorwar.ahaarly.core.barcode.CaptureSource
import com.piyushdoorwar.ahaarly.core.barcode.prefillFood
import com.piyushdoorwar.ahaarly.core.barcode.LabelPhotoGate
import com.piyushdoorwar.ahaarly.core.barcode.CaptureGap
import com.piyushdoorwar.ahaarly.core.barcode.CaptureProgress
import com.piyushdoorwar.ahaarly.core.barcode.CaptureWork
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoLabels
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoPlan
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoRole
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoUse
import com.piyushdoorwar.ahaarly.core.chat.PhotoKind
import com.piyushdoorwar.ahaarly.core.barcode.CaptureQuestions
import com.piyushdoorwar.ahaarly.core.barcode.CatalogCapturePolicy
import com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftWorker
import com.piyushdoorwar.ahaarly.data.db.DayLabelRouting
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
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.claudeAmount
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.model.mentionsNutritionLabel
import com.piyushdoorwar.ahaarly.core.model.permitsLabelValues
import com.piyushdoorwar.ahaarly.core.chat.ReplyReportPayload
import com.piyushdoorwar.ahaarly.data.auth.sendReplyReport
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
import com.piyushdoorwar.ahaarly.ui.day.PendingSend
import com.piyushdoorwar.ahaarly.ui.day.DraftActions
import com.piyushdoorwar.ahaarly.ui.day.editedDraft
import com.piyushdoorwar.ahaarly.ui.day.keepingReplaced
import java.io.File
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val SESSION_PHOTOS = 6
/** PK-17b: suffix on the sweep marker so the wider sharing rule sweeps saved foods once more. */
internal const val WIDER_SHARING_SWEEP = ":pk17b"

/** LR-08, LR-14: the line shown while text-only photos are read. */
private const val READING_ORIGINAL = "Reading the original label…"

class MyFoodsViewModel(app: Application) : AndroidViewModel(app), DraftActions {
    private val container = (app as AhaarlyApp).container
    private val catalogHelper = MyFoodsCatalogHelper(container)
    private val dao = container.database.dayDao()
    private val repository = MyFoodRepository(container.database)
    private val targetedEdits = com.piyushdoorwar.ahaarly.data.db.TargetedFoodEditRecovery(
        repository, FoodSessionStore(app.filesDir)) { container.settings.values.first().account?.id }
    val foods = repository.foods
    /** MF-21: saved foods logged in the last 30 days, newest first. */
    val lastLoggedFoods = container.database.dayDao().observeLastLoggedFoods(System.currentTimeMillis() - com.piyushdoorwar.ahaarly.core.model.FoodShelf.RECENT_DAYS * 86_400_000L)
    internal val catalogReceipts = kotlinx.coroutines.flow.combine(
        container.database.myFoodCatalog().observe(), container.settings.values
    ) { rows, preferences -> rows.filter { it.owner == preferences.account?.id } }
    internal fun canReviewSavedCatalog(food: MyFood): Boolean =
        container.versionName?.let { CatalogDraftSubmission.fromSavedLabel(food, it) } != null

    internal fun shareReviewedSavedFood(ref: FoodReference) {
        viewModelScope.launch {
            try {
                val settings = container.settings.values.first()
                val owner = settings.account?.id
                val draft = container.versionName?.let { CatalogDraftSubmission.fromSavedLabel(ref.food, it) }
                if (!settings.shareCatalogProducts || owner == null || draft == null) {
                    container.messages.show("Sign in, enable sharing and verify the label first.")
                    return@launch
                }
                if (repository.queueReviewedProduct(ref, owner, draft)) {
                    container.database.myFoodCatalog().get(ref.id)?.let {
                        com.piyushdoorwar.ahaarly.data.catalog.MyFoodCatalogWorker.enqueue(getApplication(), it)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                container.messages.show("Couldn't queue sharing. Your saved food is unchanged.")
            }
        }
    }
    private val _storing = MutableStateFlow(false)
    internal val storing = _storing.asStateFlow()
    val barcodeNudgeDismissals = container.settings.values.map { it.dismissedBarcodeNudges }
    internal fun dismissBarcodeNudge(key: String) {
        viewModelScope.launch { try { container.settings.dismissBarcodeNudge(key) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { showError("Couldn't remember this choice. Try again.") } }
    }

    internal fun attachSavedBarcode(ref: FoodReference, code: String, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val result = container.telemetry.observeSavedFoodEdit { targetedEdits.barcode(ref, code) }
                when (result) {
                    com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.COMMITTED -> {
                        container.savedFoodFeedback.committed(edit = true)
                        // PK-17a: a barcode added to a complete label food shares like any other capture.
                        try { shareAttachedBarcodeFood(ref.id) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { /* the status line offers Try again */ }
                    }
                    com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.ALREADY_MATCHES ->
                        container.messages.show("Barcode already matches.")
                    com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT -> Unit
                }
                done(result != com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT)
            }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { done(false) }
        }
    }

    /** MF-23: nothing is shared by a change; the food's status line offers that. */
    internal fun changeSavedBarcode(ref: FoodReference, code: String, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val result = container.telemetry.observeSavedFoodEdit { targetedEdits.changeBarcode(ref, code) }
                when (result) {
                    com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.COMMITTED ->
                        container.savedFoodFeedback.committed(edit = true)
                    com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.ALREADY_MATCHES ->
                        container.messages.show("Barcode already matches.")
                    com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT -> Unit
                }
                done(result != com.piyushdoorwar.ahaarly.data.db.SavedFoodEditResult.CONFLICT)
            }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { done(false) }
        }
    }

    /** MF-23: acts at once; Undo puts the same barcode back. */
    internal fun removeSavedBarcode(ref: FoodReference) {
        viewModelScope.launch {
            val removed = try { repository.removeBarcode(ref) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            if (removed == null) {
                container.messages.show("Couldn't remove the barcode. Try again.")
                return@launch
            }
            container.messages.show(AppMessage("Removed the barcode from ${removed.name ?: ref.food.label}", "Undo", onAction = {
                container.launch {
                    if (!repository.undoRemoveBarcode(removed))
                        container.messages.show("Couldn't undo. This barcode is on another food now.")
                }
            }))
        }
    }

    internal fun attachDraftBarcode(expected: MyFood, code: String, done: (Boolean) -> Unit) {
        val snapshot = _session.value
        if (snapshot.action.busy || snapshot.food != expected || !snapshot.hasProposal) return done(false)
        viewModelScope.launch {
            try {
                val existing = repository.findByBarcode(code)
                val attached = com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges.attach(
                    expected, code, existing != null && existing.id != snapshot.foodId) ?: return@launch done(false)
                if (_session.value.id != snapshot.id || _session.value.food != expected ||
                    _session.value.action.busy) return@launch done(false)
                update { state -> state.copy(food = attached, catalogBarcode = code,
                    catalogLabelPhoto = null, catalogLabelReady = false, catalogMiss = false) }
                done(true)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { done(false) }
        }
    }

    /** Day Chat barcode association is a separate review, not a log edit or automatic AI send. */
    internal fun startBarcodeFromEntry(expected: FoodEntry, code: String, onReady: () -> Unit, onError: () -> Unit) {
        if (preparingEntry) return onError()
        preparingEntry = true
        viewModelScope.launch {
            try {
                val entry = dao.entry(expected.id)?.takeIf { it.isLogged() || it.status == "proposed" } ?: return@launch onError()
                if (com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges.key(entry.asMyFood()) !=
                    com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges.key(expected.asMyFood())) return@launch onError()
                if (entry.status == "proposed" && (entry.proposal_message_id?.let { dao.message(it)?.proposal_resolution } != null ||
                    entry.editOriginal()?.let { !it.matchesEditTarget(dao.entry(it.id)) } == true)) return@launch onError()
                if (com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode(code) != code || repository.findByBarcode(code) != null)
                    return@launch onError()
                val previous = withContext(sessionWrites) { sessionStore.load() }
                if (previous != null || _session.value.turns.isNotEmpty() || _session.value.hasProposal) return@launch onError()
                val food = entry.asMyFood().copy(barcode = code, source = MyFoodSource.AI_ESTIMATE)
                val session = FoodSession(food = food, hasProposal = true, catalogBarcode = code)
                _session.value = session
                persist(session)
                onReady()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { onError() }
            finally { preparingEntry = false }
        }
    }
    private val _session = MutableStateFlow(FoodSession())
    val session = _session.asStateFlow()
    private var job: Job? = null
    private var preparingEntry = false
    private val sessionStore = FoodSessionStore(app.filesDir)
    private val sessionWrites = Dispatchers.IO.limitedParallelism(1)
    private val _pending = MutableStateFlow<SavedFoodSession?>(null)
    private val _saveRecovery = MutableStateFlow<ReviewedFoodSave?>(null)
    internal val saveRecovery = _saveRecovery.asStateFlow()
    private val _saveRecoveryError = MutableStateFlow<String?>(null)
    internal val saveRecoveryError = _saveRecoveryError.asStateFlow()
    /** MF-Q11: an unfinished session from an earlier visit, offered as Resume or Discard. */
    val pending = _pending.asStateFlow()
    private val _canSeed = MutableStateFlow(false)
    val canSeed = _canSeed.asStateFlow()

    fun refreshSeederAccess() {
        viewModelScope.launch {
            _canSeed.value = try {
                container.sessions.useSaved()?.let { container.authClient.canSeedCatalog(it) } == true
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }
        }
    }


    /**
     * PK-17a/17b: once per account and rule, share labels saved before the current sharing rule.
     * PK-17b widened the rule (brand and pack size optional), so the sweep runs once more under a
     * new marker. Later saves decide at capture time.
     */
    private suspend fun shareSavedFoodsOnce() {
        val settings = container.settings.values.first()
        val owner = settings.account?.id ?: return
        val version = container.versionName ?: return
        val marker = owner + WIDER_SHARING_SWEEP
        if (!settings.shareCatalogProducts || settings.catalogBackfillOwner == marker) return
        for (ref in repository.snapshot()) queueSavedFoodIfEligible(ref, owner, version)
        container.settings.markCatalogBackfillDone(marker)
    }

    /** PK-17a: queue one complete saved label food that has no catalog receipt yet. */
    private suspend fun queueSavedFoodIfEligible(ref: FoodReference, owner: String, version: String) {
        if (ref.food.barcode == null || ref.food.source != MyFoodSource.LABEL_PHOTO) return
        if (container.database.myFoodCatalog().get(ref.id) != null) return
        val draft = CatalogDraftSubmission.fromSavedLabel(ref.food, version) ?: return
        if (repository.queueReviewedProduct(ref, owner, draft)) {
            container.database.myFoodCatalog().get(ref.id)?.let {
                com.piyushdoorwar.ahaarly.data.catalog.MyFoodCatalogWorker.enqueue(getApplication(), it)
            }
        }
    }

    private suspend fun shareAttachedBarcodeFood(id: String) {
        val settings = container.settings.values.first()
        val owner = settings.account?.id ?: return
        val version = container.versionName ?: return
        if (!settings.shareCatalogProducts) return
        val ref = repository.snapshot().firstOrNull { it.id == id } ?: return
        // LT-12a: only a chat search saves a web food without a barcode, so this one is shared as such.
        // The page showed none. The PK-17a sweep never does this: a barcode search stays Save and share (SC-06).
        if (ref.food.source != MyFoodSource.WEB_SEARCH) return queueSavedFoodIfEligible(ref, owner, version)
        if (container.database.myFoodCatalog().get(ref.id) != null) return
        val draft = CatalogDraftSubmission.fromChatWeb(ref.food, null, version) ?: return
        if (repository.queueReviewedProduct(ref, owner, draft)) {
            container.database.myFoodCatalog().get(ref.id)?.let {
                com.piyushdoorwar.ahaarly.data.catalog.MyFoodCatalogWorker.enqueue(getApplication(), it)
            }
        }
    }

    init {
        viewModelScope.launch {
            try { shareSavedFoodsOnce() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* retried on the next My Foods open */ }
        }
        viewModelScope.launch(sessionWrites) {
            if (_session.value.turns.isEmpty()) _pending.value = sessionStore.load()
        }
        viewModelScope.launch {
            combine(FoodSessionStore.reviewedSaveChanges,
                container.settings.values.map { it.account?.id }.distinctUntilChanged()) { _, owner -> owner }
                .collect {
                    FoodSessionStore.reviewedSaveMutex.withLock {
                        try {
                            val review = withContext(sessionWrites) { sessionStore.loadReviewedSave() }
                            val owner = container.settings.values.first().account?.id
                            if (review == null) {
                                _saveRecovery.value = null
                                _saveRecoveryError.value = null
                            } else if (review.ownerId == owner) {
                                if (_saveRecovery.value != review) _saveRecoveryError.value = null
                                _saveRecovery.value = review
                            } else {
                                _saveRecovery.value = null
                                _saveRecoveryError.value = "An interrupted review belongs to a different account. Discard the review before starting another save."
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            _saveRecovery.value = null
                            _saveRecoveryError.value = "Couldn't read an interrupted save. Discard its review before starting another save."
                        }
                    }
                }
        }
    }

    internal val reportAppVersion get() = container.versionName ?: "unknown"

    internal suspend fun submitReport(turnId: String, payload: ReplyReportPayload): String? {
        val before = _session.value
        if (before.turns.none { it.id == turnId && !it.user && !it.hidden && !it.reported }) {
            return "This reply is no longer available."
        }
        container.sendReplyReport(payload)?.let { return it }
        update { state ->
            if (state.id != before.id) state else state.copy(turns = state.turns.map {
                if (it.id == turnId) it.copy(reported = true) else it
            })
        }
        return null
    }

    fun resume() {
        val saved = _pending.value ?: return
        job?.cancel()
        val photos = container.photos
        _session.value = FoodSession(
            id = saved.id, foodId = saved.foodId,
            food = if (saved.catalogLabelReady && saved.food.source == MyFoodSource.UNKNOWN)
                saved.food.copy(source = MyFoodSource.LABEL_PHOTO) else saved.food,
            hasProposal = saved.hasProposal,
            loggedSeed = saved.loggedSeed, rejectedScaledDraft = saved.rejectedScaledDraft,
            catalogBarcode = saved.catalogBarcode, catalogLabelPhoto = saved.catalogLabelPhoto,
            catalogLabelReady = saved.catalogLabelReady, seeding = saved.seeding, catalogMiss = saved.catalogMiss,
            labelReader = saved.labelReader, userFacts = saved.userFacts,
            draft = ChatDraft(saved.draftText, saved.draftPhotos.map(photos::draftPhoto).filter(File::isFile),
                remainingPhotos = saved.remainingPhotos.map(photos::draftPhoto).filter(File::isFile), referenceText = saved.referenceText,
                replaces = saved.replaces),
            turns = saved.turns.map { turn ->
                FoodTurn(turn.sentAt, turn.user, turn.text, Json.parseToJsonElement(turn.blocks) as JsonArray,
                    turn.photos.map(photos::draftPhoto).filter(File::isFile), turn.hidden,
                    turn.id ?: RecordIds.new(), turn.unanswered, turn.replyFailure,
                    stoppedText = turn.stoppedText, aiModel = turn.aiModel, promptVersion = turn.promptVersion, reported = turn.reported,
                    localOnly = turn.localOnly, withheldPhotos = turn.withheldPhotos, photoFallbackUsed = turn.photoFallbackUsed,
                    photoPlan = turn.photoPlan, phoneRead = turn.phoneRead)
            },
        )
        _pending.value = null
    }

    fun discardPending() {
        val saved = _pending.value ?: return
        _pending.value = null
        saved.photoNames.map(container.photos::draftPhoto).forEach(File::delete)
        viewModelScope.launch(sessionWrites) {
            sessionStore.save(null)
            finishDraftLearning(saved.id, if (saved.seeding) null else "discarded")
        }
    }

    private fun persist(session: FoodSession) {
        val saved = SavedFoodSession(
            id = session.id, foodId = session.foodId, draftText = session.draft.text,
            draftPhotos = session.draft.photos.map(File::getName),
            turns = session.turns.map {
                SavedFoodTurn(it.sentAt, it.user, it.text, it.blocks.toString(), it.photos.map(File::getName), it.hidden,
                    it.id, it.unanswered, it.replyFailure, it.stoppedText, it.aiModel, it.promptVersion, it.reported, it.localOnly,
                    it.withheldPhotos, it.photoFallbackUsed, it.photoPlan, it.phoneRead)
            },
            food = session.food, hasProposal = session.hasProposal,
            loggedSeed = session.loggedSeed, rejectedScaledDraft = session.rejectedScaledDraft,
            catalogBarcode = session.catalogBarcode, catalogLabelPhoto = session.catalogLabelPhoto,
            catalogLabelReady = session.catalogLabelReady, seeding = session.seeding, catalogMiss = session.catalogMiss,
            labelReader = session.labelReader, userFacts = session.userFacts,
            remainingPhotos = session.draft.remainingPhotos.map(File::getName), referenceText = session.draft.referenceText,
            replaces = session.draft.replaces,
        )
        viewModelScope.launch(sessionWrites) {
            try {
                sessionStore.save(saved)
            } catch (_: Exception) {
                // The session stays in memory; the next change tries again.
            }
        }
    }

    fun start(food: FoodReference? = null, seed: MyFood? = null, labelPhoto: Boolean = false, seeding: Boolean = false,
        catalogMiss: Boolean = false) {
        val initial = CatalogCapturePolicy.initialFood(food, seed, labelPhoto, seeding)
        end()
        val fixed = ScanFirstCapture.from(initial.barcode, catalogMiss && labelPhoto)
        val session = FoodSession(
            foodId = food?.id, food = fixed.applyTo(initial),
            hasProposal = food != null || seed?.name != null, labelPhotoRequested = labelPhoto,
            catalogBarcode = fixed.barcode?.value?.takeIf { labelPhoto }, seeding = seeding,
            catalogMiss = fixed.catalogMiss,
        )
        _session.value = session
        // MF-Q11 / PK-12: a barcode-only capture is already unfinished work.
        if (session.catalogBarcode != null) persist(session)
    }

    internal fun startFromEntry(entryId: String, actionId: String?, onReady: () -> Unit, onError: () -> Unit) {
        if (preparingEntry) return
        preparingEntry = true
        viewModelScope.launch {
            try {
                val entry = dao.entry(entryId)?.takeIf { it.isLogged() || it.status == "proposed" } ?: return@launch onError()
                if (entry.status == "proposed" && (entry.proposal_message_id?.let { dao.message(it)?.proposal_resolution } != null ||
                    entry.editOriginal()?.let { !it.matchesEditTarget(dao.entry(it.id)) } == true)) return@launch onError()
                val source = sourceTurns(entry)
                val volume = container.database.drinkDao().linked(entry.id)?.takeUnless { it.status == "pending_delete" }?.volumeMl
                // MF-18, CL-09c: the chat already read the photos; seed its record, never the photos.
                val seed = entry.loggedFoodSeed(source.mapNotNull(ChatMessage::text), actionId, volume)
                    .copy(photoRecord = photoRecord(entry, source))
                val turn = FoodTurn(System.currentTimeMillis(), true, "", JsonArray(listOf(RequestPlan.text(seed.prompt()))),
                    hidden = true, unanswered = true)
                val session = FoodSession(turns = listOf(turn), loggedSeed = seed)
                val saved = withContext(sessionWrites) { sessionStore.load() }
                if (saved != null || _session.value.turns.isNotEmpty()) return@launch onError()
                _session.value = session
                persist(session)
                onReady()
                sendTurn(turn.id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                onError()
            } finally {
                preparingEntry = false
            }
        }
    }

    /** MF-18: the source turns' photo record and the proposal's label for this item. */
    private suspend fun photoRecord(entry: FoodEntry, source: List<ChatMessage>): List<String> {
        val proposal = entry.proposal_message_id?.let { dao.message(it) } ?: return emptyList()
        val messages = dao.messages(proposal.chat_id)
        val turns = source.filter { it.imagePaths().isNotEmpty() }.map { turn ->
            val reply = messages.dropWhile { it.id != turn.id }.drop(1)
                .firstOrNull { it.role == "assistant" && !it.text.isNullOrBlank() }?.text
            ChatPhotoTurn(Json.decodeFromString<JsonArray>(turn.api_content), turn.text, reply)
        }
        return chatPhotoRecord(turns, Json.decodeFromString<JsonArray>(proposal.api_content), entry.name)
    }

    private suspend fun sourceTurns(entry: FoodEntry): List<ChatMessage> {
        val proposal = entry.proposal_message_id?.let { dao.message(it) } ?: return emptyList()
        val earlier = dao.messages(proposal.chat_id).takeWhile { it.id != proposal.id }.filter(ChatMessage::isSentByMe)
        val name = folded(entry.name)
        return earlier.takeLast(12).filter { it == earlier.lastOrNull() ||
            (name.isNotBlank() && " $name " in " ${folded(it.text.orEmpty())} ") }.takeLast(6)
    }

    /** PK-14/15: answer a missing field locally; a typed fact is not a second AI request. */
    internal fun answerCaptureGap(key: String, text: String, fromComposer: Boolean = false): Boolean {
        val before = _session.value
        if (!before.captureMode || before.action.busy || before.draft.photos.isNotEmpty() ||
            before.turns.any { it.unanswered }) return false
        if (!fromComposer && CaptureQuestions.gaps(before.food, includeBarcode = false).firstOrNull()?.key != key) return false
        val food = CaptureQuestions.apply(before.food, key, text) ?: return false
        val turn = FoodTurn(System.currentTimeMillis(), true, text.trim(), JsonArray(emptyList()), localOnly = true)
        update { state -> state.copy(food = food, hasProposal = true, turns = state.turns + turn,
            userFacts = state.userFacts + key,
            catalogLabelReady = state.catalogLabelReady && !CaptureQuestions.hasManualNutrition(state.userFacts + key),
            draft = if (fromComposer) state.draft.copy(text = "", photos = emptyList(), dictated = false) else state.draft, action = ChatAction()) }
        return true
    }

    internal fun requestCapturePhoto(key: String) {
        // Front-of-pack evidence must not discard an already captured nutrition table.
        if (key in setOf("name", "brand", "pack_size")) update { it.copy(labelPhotoRequested = true) }
        else retakeLabelPhoto()
    }

    fun clearLabelPhotoRequest() = update { it.copy(labelPhotoRequested = false) }

    fun retakeLabelPhoto() = update {
        it.copy(labelPhotoRequested = true, catalogLabelPhoto = null, catalogLabelReady = false)
    }

    internal fun reviewCatalogSubmission(food: MyFood, onReady: (CatalogDraftReview?) -> Unit) {
        val snapshot = _session.value
        viewModelScope.launch {
            val review = catalogHelper.reviewSubmission(snapshot, food)
            if (_session.value.id == snapshot.id) onReady(review)
        }
    }

    internal fun submitSeed(draft: CatalogDraftSubmission, onComplete: (Boolean) -> Unit, onFailure: () -> Unit) {
        val snapshot = _session.value
        if (snapshot.action.busy) { onFailure(); return }
        if (!snapshot.seeding || snapshot.foodId != null || draft.barcode != snapshot.catalogBarcode ||
            draft.source != "label_photo" || draft.labelReader !in setOf("claude_text", "claude_image") ||
            CaptureQuestions.hasManualNutrition(snapshot.userFacts)
        ) {
            showError("Complete the current label capture before submitting.")
            onFailure()
            return
        }
        work {
            when (val result = catalogHelper.submitSeed(draft)) {
                is SeedSubmitResult.Complete -> {
                    onComplete(result.alreadyListed)
                }
                is SeedSubmitResult.Failed -> {
                    showError(result.message)
                    onFailure()
                }
            }
        }
    }

    fun end(discarded: Boolean = false) {
        job?.cancel()
        val previous = _session.value
        (previous.draft.allPhotos + previous.turns.flatMap(FoodTurn::photos)).forEach(File::delete)
        _session.value = FoodSession()
        viewModelScope.launch(sessionWrites) {
            sessionStore.save(null)
            finishDraftLearning(previous.id, if (discarded && !previous.seeding) "discarded" else null)
        }
    }

    private suspend fun finishDraftLearning(sessionId: String, outcome: String?, editBucket: String? = null) {
        // Diagnostics must not turn a committed food save into a failed user action.
        try { container.telemetry.finishMyFoodLearning(sessionId, outcome, editBucket) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { }
    }

    // MF-Q11: leaving the screen or the app keeps the session; only Save or Discard ends it.
    override fun onCleared() { job?.cancel() }

    internal fun store(
        food: MyFood, id: String?, onSaved: () -> Unit, onError: (Exception?) -> Unit, sourceAction: String? = null,
        catalogDraft: CatalogDraftSubmission? = null,
        turnOffSharing: Boolean = false,
        operationId: String,
        sessionId: String? = null,
        original: MyFood? = null,
    ) {
        if (_session.value.seeding || id != null && original == null ||
            !_storing.compareAndSet(false, true)) {
            onError(null)
            return
        }
        val current = _session.value
        val hadAiTurns = sessionId != null && current.turns.any { !it.localOnly }
        val editBucket = if (sessionId != null && current.id == sessionId && !current.seeding)
            com.piyushdoorwar.ahaarly.core.telemetry.myFoodReviewEditBucket(current.food, food) else null
        viewModelScope.launch {
            var savedLocally = false
            try {
                FoodSessionStore.reviewedSaveMutex.withLock {
                val owner = container.settings.values.first().account?.id
                val previous = withContext(sessionWrites) { sessionStore.loadReviewedSave() }
                val requested = ReviewedFoodSave(operationId, id ?: operationId, food, original,
                    sourceAction, sessionId, owner, turnOffSharing, catalogDraft, editBucket)
                val review = if (previous == null) requested else {
                    // The original target and operation identity remain fixed across corrections.
                    if (previous.targetedEdit || previous.ownerId != owner || previous.operationId != requested.operationId ||
                        previous.recordId != requested.recordId || previous.sourceAction != sourceAction ||
                        previous.sessionId != sessionId) {
                        _saveRecoveryError.value = "Check or discard the interrupted save in My Foods first."
                        onError(null)
                        return@launch
                    }
                    if (previous.food != food || previous.catalogDraft != catalogDraft ||
                        previous.turnOffSharing != turnOffSharing) {
                        if (repository.inspectReviewed(previous) != ReviewedFoodSaveState.READY) {
                            _saveRecoveryError.value = "The earlier review may already be saved. Check it before changing the food."
                            onError(null)
                            return@launch
                        }
                        previous.copy(food = food, turnOffSharing = turnOffSharing, catalogDraft = catalogDraft,
                            aiReviewEditBucket = editBucket)
                    } else previous
                }
                withContext(sessionWrites) { sessionStore.saveReviewedSave(review) }
                _saveRecovery.value = review
                _saveRecoveryError.value = null
                val result = completeReviewedSave(review)
                if (result == ReviewedFoodSaveResult.CONFLICT) {
                    _saveRecoveryError.value = "The saved food or source action changed. Review the current record before trying again."
                    onError(null)
                    return@launch
                }
                savedLocally = true
                if (result == ReviewedFoodSaveResult.COMMITTED) {
                    container.savedFoodFeedback.committed(edit = id != null)
                    // LT-12a: a barcode typed or scanned in the editor shares a web-found food too.
                    if (id != null && original?.barcode == null && food.barcode != null &&
                        food.source == MyFoodSource.WEB_SEARCH) {
                        try { shareAttachedBarcodeFood(id) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { /* the food is saved; sharing is not retried here */ }
                    }
                }
                onSaved()
                // No recovered operation repeats catalog submission or success telemetry.
                if (result == ReviewedFoodSaveResult.COMMITTED) {
                    val mode = when {
                        hadAiTurns -> "ai_chat"
                        !food.barcode.isNullOrBlank() -> "barcode"
                        else -> "manual_edit"
                    }
                    viewModelScope.launch {
                        try { container.telemetry.recordFeature("my_food_saved", "my_foods", detail = mode) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { }
                    }
                    // SC-12b: the product-only receipt was committed with the food.
                    // AppContainer schedules independently of this editor's lifetime.
                }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (savedLocally) {
                    container.messages.show("Food saved locally. Reopen My Foods to check it.")
                } else {
                    _saveRecoveryError.value = "Couldn't finish checking the save. Your reviewed food is retained."
                    onError(e)
                }
            } finally { _storing.value = false }
        }
    }

    private suspend fun completeReviewedSave(review: ReviewedFoodSave): ReviewedFoodSaveResult {
        check(container.settings.values.first().account?.id == review.ownerId)
        if (repository.inspectReviewed(review) == ReviewedFoodSaveState.READY && review.turnOffSharing) {
            container.settings.setShareCatalogProducts(false)
            CatalogDraftWorker.cancelPendingAndWait(getApplication())
            dao.cancelPackagedShares()
        }
        check(container.settings.values.first().account?.id == review.ownerId)
        val preferences = container.settings.values.first()
        val safeReview = if (review.catalogDraft != null && preferences.shareCatalogProducts &&
            preferences.account?.id != null && preferences.account?.id == review.ownerId && !review.turnOffSharing) {
            review
        } else review.copy(catalogDraft = null)
        val audit = container.telemetry.startWriteAttemptAudit(if (review.targetedEdit) "my_food_edit" else "my_food_save")
        val result = try {
            repository.saveReviewed(safeReview)
        } catch (e: Exception) {
            audit("uncertain")
            throw e
        }
        audit(when (result) {
            ReviewedFoodSaveResult.COMMITTED -> "acknowledged"
            ReviewedFoodSaveResult.RECONCILED -> if (review.targetedEdit) "already_matches" else "reconciled"
            ReviewedFoodSaveResult.CONFLICT -> "receipt_conflict"
        })
        if (result != ReviewedFoodSaveResult.CONFLICT) {
            // A reconciled operation may already have reported success before a restart.
            // Consume without reporting rather than claim a second confirmation.
            review.sessionId?.let { finishDraftLearning(it,
                if (result == ReviewedFoodSaveResult.COMMITTED) "confirmed" else null,
                review.aiReviewEditBucket) }
            // Clear the matching chat before its receipt; a process death between
            // the two cleanup steps still leaves a safe receipt to check.
            try {
                val saved = withContext(sessionWrites) {
                    val session = review.sessionId?.let(sessionStore::finishSessionIf)
                    sessionStore.saveReviewedSave(null)
                    session to sessionStore.load()
                }
                if (review.sessionId != null) {
                    _pending.value = saved.second
                    if (_session.value.id == review.sessionId) _session.value = FoodSession()
                }
                saved.first?.photoNames?.map(container.photos::draftPhoto)?.forEach(File::delete)
                _saveRecovery.value = null
                _saveRecoveryError.value = null
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                // The database has already committed. Keep the review for a later
                // cleanup check, but never claim that the food failed to save.
                _saveRecoveryError.value = "Food saved on this phone. Couldn't clear the interrupted review. Check it again."
            }
        }
        return result
    }

    /** Explicit recovery, never an automatic write at startup, never a catalog submission. */
    internal fun retryReviewedSave() {
        val review = _saveRecovery.value ?: return
        if (!_storing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                FoodSessionStore.reviewedSaveMutex.withLock {
                // A stale visible card cannot retry an operation that has since been replaced.
                if (withContext(sessionWrites) { sessionStore.loadReviewedSave() } != review) {
                    _saveRecoveryError.value = "The interrupted review changed. Reopen My Foods to check it."
                    return@launch
                }
                val result = completeReviewedSave(review)
                when (result) {
                    ReviewedFoodSaveResult.COMMITTED -> container.savedFoodFeedback.committed(edit = review.original != null)
                    ReviewedFoodSaveResult.RECONCILED ->
                        container.messages.show("Food was already saved.")
                    ReviewedFoodSaveResult.CONFLICT ->
                        _saveRecoveryError.value = "The saved food or source action changed. Review the current record before trying again."
                }
                // Matching session cleanup (including deferred evidence) is owned by completeReviewedSave.
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _saveRecoveryError.value = "Couldn't finish checking the save. Try again." }
            finally { _storing.value = false }
        }
    }

    internal fun discardReviewedSave() {
        val displayed = _saveRecovery.value
        if (!_storing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                FoodSessionStore.reviewedSaveMutex.withLock {
                    val latest = try { withContext(sessionWrites) { sessionStore.loadReviewedSave() } }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    // A null visible snapshot can represent a corrupt or foreign review,
                    // but must not erase a newer same-account review.
                    if (latest != displayed && (displayed != null ||
                        latest?.ownerId == container.settings.values.first().account?.id)) {
                        _saveRecoveryError.value = "The interrupted review changed. Check it again."
                        return@launch
                    }
                    withContext(sessionWrites) { sessionStore.saveReviewedSave(null) }
                    _saveRecovery.value = null
                    _saveRecoveryError.value = null
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _saveRecoveryError.value = "Couldn't discard the review. Try again." }
            finally { _storing.value = false }
        }
    }

    private val _deletion = MutableStateFlow<FoodDeleteAttempt?>(null)
    internal val deletion = _deletion.asStateFlow()

    internal fun requestDeletion(ref: FoodReference) {
        if (_deletion.value == null) _deletion.value = FoodDeleteAttempt(ref.id, ref.food.label)
    }

    internal fun dismissDeletion(id: String) {
        if (_deletion.value?.canDismiss(id) == true) _deletion.value = null
    }

    internal fun confirmDeletion(id: String) {
        val attempt = _deletion.value?.begin(id) ?: return
        _deletion.value = attempt
        viewModelScope.launch {
            var deleted: com.piyushdoorwar.ahaarly.data.db.DeletedFood? = null
            val result = attempt.execute { deleted = repository.deleteForUndo(it) }
            if (_deletion.value == attempt) _deletion.value = result
            deleted?.let { food ->
                // MF-22: the delete is done; Undo saves the same food again under the same ID.
                container.messages.show(AppMessage("Deleted ${food.name ?: attempt.label}", "Undo", onAction = {
                    container.launch {
                        if (!repository.undoDelete(food)) container.messages.show("Couldn't undo. This barcode is on another food now.")
                    }
                }))
            }
        }
    }

    internal data class CapturePhotoSelection(val sessionId: String, val draft: ChatDraft, val choices: List<List<Int>>)
    private val _capturePhotoSelection = MutableStateFlow<CapturePhotoSelection?>(null)
    internal val capturePhotoSelection = _capturePhotoSelection.asStateFlow()
    internal fun dismissCapturePhotoSelection() { _capturePhotoSelection.value = null }
    internal fun selectCapturePhotos(selection: CapturePhotoSelection, indices: List<Int>) {
        val current = _session.value
        if (current.action.busy || _capturePhotoSelection.value != selection ||
            current.id != selection.sessionId || current.draft != selection.draft || indices !in selection.choices) return
        dismissCapturePhotoSelection()
        update { it.copy(draft = it.draft.selectEvidence(indices),
            action = ChatAction(labelHint = "Selected pack. Enter only its own details; other evidence is kept separately.")) }
    }

    override fun type(text: String) = update { it.copy(draft = it.draft.copy(text = text).keepingReplaced()) }

    override fun appendDictation(draftId: String, transcript: String) {
        if (_session.value.id != draftId) return
        update { state -> state.copy(draft = state.draft.copy(text = com.piyushdoorwar.ahaarly.core.text.TextLimit.cut(listOf(state.draft.text, transcript)
            .filter(String::isNotBlank).joinToString(" "), com.piyushdoorwar.ahaarly.core.text.TextLimit.CHAT))) }
    }

    override fun removePhoto(file: File) {
        update { it.copy(draft = it.draft.copy(photos = it.draft.photos - file).keepingReplaced()) }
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
                val inSession = (current.draft.allPhotos + current.turns.flatMap(FoodTurn::photos)).distinct().size
                val slots = minOf(PhotoPolicy.MAX_ATTACHMENTS - current.draft.allPhotos.size, SESSION_PHOTOS - inSession)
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

    override fun stopReply() = endReply(ReplyFailure.STOPPED)

    /** SR-02, CL-26: the same path for my Stop and for the turn limit. */
    private fun endReply(reason: String) {
        val current = _session.value.action
        if (!current.canStopReply) return
        update { it.copy(action = current.stoppingReply(reason)) }
        job?.cancel()
    }

    override fun send() = sendTurn(null)

    override fun sendWithoutPhoto() {
        if (_session.value.action.busy) return
        update { it.copy(draft = it.draft.copy(photos = emptyList())) }
        send()
    }

    fun retryReply(id: String) = sendTurn(id)

    fun answerChoice(toolId: String, values: List<String>) {
        val last = _session.value.turns.lastOrNull()?.takeUnless { it.user || it.hidden } ?: return
        val asked = ChoiceQuestion.fromBlocks(last.blocks)?.takeIf { it.toolId == toolId } ?: return
        val picked = asked.question.options.filter { it.value in values }
        if (picked.isEmpty() || picked.size != values.size || (!asked.question.multi && picked.size != 1)) return
        sendTurn(id = null, picked = picked)
    }

    /** FU-07, FR-07: my message goes back to the composer; the stored turn does not change. */
    internal fun editTurn(id: String, done: () -> Unit) {
        val before = _session.value
        if (before.action.busy) return
        val turn = before.turns.firstOrNull { it.id == id && it.user } ?: return
        viewModelScope.launch {
            val copies = try {
                container.photos.copyStaged(turn.photos)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showError("Couldn't copy the photos of this message. Try again.")
                return@launch
            }
            val now = _session.value
            if (now.id != before.id || now.action.busy) {
                copies.forEach(File::delete)
                return@launch
            }
            _capturePhotoSelection.value = null
            update { it.copy(draft = editedDraft(turn.text, copies, id.takeIf { turn.unanswered })) }
            now.draft.allPhotos.forEach(File::delete)
            done()
        }
    }

    /** FR-07: the corrected message takes the unanswered one's place, with its photos. */
    private fun List<FoodTurn>.replacing(id: String?): List<FoodTurn> {
        val old = firstOrNull { id != null && it.id == id && it.unanswered } ?: return this
        old.photos.forEach(File::delete)
        return this - old
    }

    fun discardReply(id: String) {
        val state = _session.value
        if (state.action.busy) return
        val turn = state.turns.firstOrNull { it.id == id && it.unanswered } ?: return
        update { it.copy(turns = it.turns - turn) }
        turn.photos.forEach(File::delete)
    }

    private fun failReply(id: String, reason: String, detail: String? = null, partial: String? = null) {
        update { state -> state.copy(turns = state.turns.map { turn ->
            // LR-14: a second look that fails leaves the answered message and its draft as they are.
            if (turn.id == id && turn.unanswered) turn.copy(replyFailure = reason, failureDetail = detail, stoppedText = partial) else turn
        }, action = ChatAction()) }
    }

    private fun sendTurn(id: String?, picked: List<ChoiceOption>? = null) {
        val before = _session.value
        val retry = id?.let { before.turns.firstOrNull { turn -> turn.id == id && turn.unanswered } ?: return }
        if (retry != null && !ReplyFailure.canRetry(retry.replyFailure)) return
        val original = picked?.let { ChatDraft(text = it.joinToString(", ", transform = ChoiceOption::label)) } ?: before.draft
        if (retry == null && original.text.isBlank() && original.photos.isEmpty()) return
        if (retry == null && picked == null && before.captureMode && original.photos.isEmpty() &&
            before.food.size.isNullOrBlank()) {
            val size = CaptureQuestions.typedPackSize(original.text)
            val explicitlyPack = original.text.contains("pack", ignoreCase = true)
            if (size != null && (explicitlyPack || CaptureQuestions.gaps(before.food, false).firstOrNull()?.key == "pack_size") &&
                answerCaptureGap("pack_size", size, fromComposer = true)) return
        }
        val pending = if (retry == null) PendingSend(RecordIds.new(), before.id, original, picked == null) else null
        work(sending = true, pendingSend = pending,
            status = if ((retry?.photos ?: original.photos).isNotEmpty()) "Reading your photos…" else null) {
            // PK-13 / LR-01: inspect staged photographs before any remote request, even without an API key.
            val newPhotos = retry?.photos ?: original.photos
            // LR-18: the checklist follows each photo as the phone reads it.
            val earlierRead = retry?.phoneRead.orEmpty()
            if (before.captureMode) update { it.copy(action = it.action.copy(capture = CaptureWork(earlierRead, newPhotos.isEmpty()))) }
            var phoneRead = earlierRead
            val evidence = mutableListOf<com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead>()
            newPhotos.forEachIndexed { index, photo ->
                evidence += container.photos.readLabel(photo)
                phoneRead = earlierRead + CaptureProgress.phone(evidence.flatMap { it.barcodes }, evidence.mapNotNull { it.reading.capture })
                if (before.captureMode || before.loggedSeed == null && evidence.any { it.reading.isLabel || it.barcodes.isNotEmpty() })
                    update { it.copy(action = it.action.copy(capture = CaptureWork(phoneRead, index == newPhotos.lastIndex))) }
            }
            val expected = before.fixedBarcode().barcode?.value
            // LR-12: the first photos that show a table or a barcode make this a capture session.
            val capturing = before.captureMode || before.loggedSeed == null &&
                evidence.any { it.reading.isLabel || it.barcodes.isNotEmpty() }
            val identityIssue = DayLabelRouting.captureIdentityIssue(expected, evidence, onePack = capturing)
            if (identityIssue != null) {
                // Fresh sends keep the composer and fixed facts untouched. A persisted
                // invalid turn cannot be retried unchanged after this local check.
                if (retry != null) failReply(retry.id, ReplyFailure.AMBIGUOUS_PRODUCT)
                else {
                    val choices = if (before.loggedSeed == null && !before.seeding &&
                        (expected != null || before.foodId == null && !before.hasProposal && before.turns.isEmpty()))
                        DayLabelRouting.captureChoices(expected, evidence) else emptyList()
                    if (choices.isNotEmpty() && _session.value.id == before.id && _session.value.draft == original)
                        _capturePhotoSelection.value = CapturePhotoSelection(before.id, original, choices)
                    showError(identityIssue.reason + " Your draft is unchanged.")
                }
                return@work
            }
            // LR-05: only use a single unambiguous label, never silently ignore a typed instruction.
            val local = evidence.singleOrNull()
            val capture = local?.reading?.capture
            if (retry == null && picked == null && original.text.isBlank() && before.loggedSeed == null &&
                CatalogCapturePolicy.localRulesOnlyAllowed(before.seeding) && capture != null && before.turns.none { it.unanswered && it.id != original.replaces }) {
                val decoded = local.barcodes.singleOrNull()
                if (local.barcodes.size <= 1) {
                    val food = capture.prefillFood(before.food.copy(barcode = expected ?: decoded))?.let {
                        runCatching {
                            val kept = if (before.recheckCapture) CatalogCapturePolicy.preserveSaved(before.food, it) else it
                            CaptureQuestions.protect(before.food, kept, before.userFacts)
                        }.getOrNull()
                    }
                    if (food != null) {
                        // Local OCR replaces the active draft, not an AI-generated proposal.
                        finishDraftLearning(before.id, "superseded")
                        val turn = FoodTurn(System.currentTimeMillis(), true, "", JsonArray(emptyList()),
                            original.photos, id = requireNotNull(pending).id, localOnly = true)
                        update { state -> state.copy(food = food, hasProposal = true, draft = state.draft.copy(text = "", photos = emptyList(), dictated = false, replaces = null),
                            turns = state.turns.replacing(original.replaces) + turn, catalogBarcode = expected ?: decoded,
                            catalogLabelPhoto = original.photos.single().name, catalogLabelReady = false,
                            labelReader = "ocr_rules", action = ChatAction()) }
                        return@work
                    }
                }
            }
            val sessionToken = container.sessions.useSaved()
            if (sessionToken == null) {
                if (retry != null) failReply(retry.id, ClaudeErrorReason.AUTH)
                else update { it.copy(action = ChatAction(error = "Sign in again to use AI.")) }
                return@work
            }
            val completed = before.turns.filterNot { it.unanswered || it.localOnly }
            // LR-12, LR-15, LR-16: choose per photo once; a retry keeps the choice of its first try.
            val packPhotos = evidence.map(DayLabelRouting::photo)
            val openGaps = CaptureQuestions.gaps(before.food, includeBarcode = false)
            val hasTable = packPhotos.any { it.role == PackPhotoRole.NUTRITION_TABLE }
            val photoPlan = when {
                retry != null -> retry.photoPlan
                evidence.isEmpty() || !capturing && !hasTable -> null
                else -> (if (capturing) PackPhotoPlan.capture(packPhotos, openGaps.map(CaptureGap::key)) else PackPhotoPlan.chat(packPhotos))
                    .mapIndexed { index, attached -> PackPhotoUse(newPhotos[index].name, packPhotos[index].role, attached) }
            }
            val withhold = retry?.withheldPhotos ?: photoPlan.orEmpty().any { !it.attached }
            val photoBlocks = when {
                retry != null || photoPlan == null -> emptyList()
                capturing -> DayLabelRouting.captureBlocks(evidence, photoPlan, openGaps.map(CaptureGap::label))
                else -> DayLabelRouting.blocks(evidence).filterNot(DayLabelRouting::isIndexBlock)
            }
            val decoded = evidence.flatMap { it.barcodes }.distinct().singleOrNull()
            val fixed = ScanFirstCapture.from(expected ?: decoded.takeIf { capturing || withhold }, before.catalogMiss,
                if (expected == null) CaptureSource.PHOTO_BARCODE else CaptureSource.SCAN)
            val prefix = completed.lastOrNull()?.takeUnless(FoodTurn::user)?.blocks.orEmpty()
                .map { it.jsonObject }.filter { it["type"]?.jsonPrimitive?.contentOrNull == "tool_use" }
                .map { tool ->
                    val toolId = tool.getValue("id").jsonPrimitive.content
                    if (tool["name"]?.jsonPrimitive?.contentOrNull == ChoiceQuestion.TOOL) {
                        ChoiceQuestion.toolResult(toolId, picked?.map(ChoiceOption::value))
                    } else buildJsonObject {
                        put("type", "tool_result")
                        put("tool_use_id", toolId)
                        put("content", if (tool["name"]?.jsonPrimitive?.contentOrNull == RequestPlan.LABEL_PHOTO_TOOL)
                            "The photo is no longer available." else "The draft was displayed for review.")
                    }
                }
            val input = retry?.blocks ?: JsonArray(RequestPlan.textBlocks(
                before.loggedSeed?.prompt(includeSource = false).orEmpty(),
                if (before.hasProposal) "Current editable draft:\n${Json.encodeToString(before.food.copy(barcode = null, source = MyFoodSource.UNKNOWN, sourceUrl = null))}" else "",
                if (before.catalogBarcode != null) {
                    "Use only values legible on the photographed product label. " +
                        "Prefer nutrition per 100 g or 100 ml. Ask for missing label values instead of estimating them. " +
                        "Use the most recently retaken back-of-pack photo for the nutrition values. " +
                        "If no photo or text shows the product name, leave it empty; the app asks for it."
                } else "",
                if (before.seeding && capture != null)
                    "The local rules read a nutrition table, but calibration is pending. Independently read the printed values from OCR text for this seed draft; request the photo only if needed."
                else "",
                if (capturing || withhold) {
                    "App capture facts: user-fixed fields: ${before.userFacts.sorted().joinToString(", ")}. " +
                        "Read missing facts from the supplied evidence, not known fields. " +
                        "Remaining gaps in priority order: ${openGaps.joinToString(", ") { it.key }}. " +
                        "If evidence is insufficient and the reference portion is known, return a packaged partial draft " +
                        "with the facts read so far, empty name if unknown and null for unread nutrients or identity. " +
                        "Never invent a reference portion. The app asks the first still-missing field. " +
                        "Do not ask for a field already present. If complete, return the draft without another question."
                } else "",
                original.text.trim(),
            ) + photoBlocks)
            val barcodeContext = RequestPlan.text(fixed.context())
            // Retry keeps the original turn; add the app's fixed fact if this is a legacy draft.
            val withBarcode = if (barcodeContext in input) input else JsonArray(input + barcodeContext)
            val requestBlocks = RequestPlan.withToolResults(withBarcode, prefix)
            val turn = retry?.copy(blocks = requestBlocks)
                ?: FoodTurn(System.currentTimeMillis(), true, original.text.trim(), requestBlocks, original.photos,
                    id = requireNotNull(pending).id, unanswered = true, withheldPhotos = withhold, photoPlan = photoPlan,
                    phoneRead = if (capturing) phoneRead else emptySet())
            update { state ->
                val action = state.action.copy(turnId = turn.id, pendingSend = null, status = null)
                val code = fixed.barcode?.value
                val replaced = original.replaces?.let { id -> state.turns.firstOrNull { it.id == id && it.unanswered } }
                    ?.photos.orEmpty().map(File::getName)
                val labelPhoto = state.catalogLabelPhoto?.takeIf { it !in replaced } ?: turn.photos.singleOrNull()?.name
                    ?.takeIf { code != null }
                if (retry == null) state.copy(turns = state.turns.replacing(original.replaces) + turn,
                    draft = if (picked == null) state.draft.copy(text = "", photos = emptyList(), dictated = false, replaces = null) else state.draft,
                    action = action, catalogLabelPhoto = labelPhoto,
                    food = fixed.applyTo(state.food), catalogBarcode = state.catalogBarcode ?: code.takeIf { capturing || withhold })
                else state.copy(action = action, catalogLabelPhoto = labelPhoto)
            }
            // MR-03, MR-12: a turn that adds photos goes to the tier of their kind.
            var route = ModelRouting.chat(newPhotos = turn.apiPhotos().isNotEmpty(), kind = if (capturing) PhotoKind.LABEL
                else DayLabelRouting.kind(evidence))
            // SK-04, SK-05, SK-07a: a rejected draft goes back to Claude with the reasons.
            val correction = SkillLimits.CorrectionBudget()
            val limit = com.piyushdoorwar.ahaarly.core.chat.ReplyLimit()
            val requested = (completed + turn).toMutableList()
            var gate = LabelPhotoGate(turn.withheldPhotos, turn.photoFallbackUsed)
            var releasedThisAttempt = false
            val generation = container.telemetry.learningGeneration()
            val learning = com.piyushdoorwar.ahaarly.core.telemetry.LearningExecution().apply {
                skill = "my_food_editor"
                this.retry = retry != null
                photoCount = turn.photos.size
            }
            // LR-14: set once the first reply is stored and its text-only photos are being read.
            var firstDraft: MyFood? = null
            var lookingAgain = false
            fun release(calls: List<JsonObject>, reply: JsonArray, hiddenReply: FoodTurn? = null) {
                val files = turn.textOnlyPhotos()
                gate = gate.copy(requested = true)
                releasedThisAttempt = true
                learning.lookups++
                val now = System.currentTimeMillis()
                val labels = turn.photoPlan?.let { plan ->
                    PackPhotoLabels.released(plan, files.map(File::getName).toSet(),
                        CaptureQuestions.gaps(_session.value.food, includeBarcode = false).map(CaptureGap::label).takeIf { capturing }.orEmpty(),
                        pack = capturing)
                }
                val results = if (calls.isEmpty()) JsonArray(emptyList())
                    else SkillLimits.results(calls, "Original label photographs attached. Read only the missing facts.", error = false)
                requested += hiddenReply?.copy(hidden = true) ?: FoodTurn(now, false, "", reply, hidden = true)
                requested += FoodTurn(now, true, "", JsonArray(results + RequestPlan.textBlocks(labels.orEmpty(),
                    if (hiddenReply != null) "The user has not seen your last reply. Send the whole draft again with what these photos add. " +
                        "Ask only for what no photo shows." else "")), files, hidden = true)
                route = ModelRouting.requestedLabel(route)
            }
            var qualityOutcome = "local_failure"
            var qualityError = "local_failure"
            try {
            while (true) {
                val first = requested.indices.reversed().asSequence().filter { requested[it].user && !requested[it].hidden }
                    .drop(12).firstOrNull() ?: 0
                // Spec 13: photos from turns outside the window stay with the session's first request turn.
                // LR-06/08: withholding is per turn (FoodTurn.apiPhotos); completed turns keep their
                // images so the request window stays append-only (spec 14).
                val earlierPhotos = requested.take(first).flatMap(FoodTurn::apiPhotos).distinct()
                val plan = withContext(Dispatchers.IO) {
                    requested.drop(first).mapIndexed { i, turn -> toRequest(i, turn, if (i == 0) earlierPhotos else emptyList()) }
                }
                val withPhotos = turn.apiPhotos().isNotEmpty() || releasedThisAttempt
                learning.attempts++
                learning.tier = route.tier.name.lowercase()
                learning.recordRoute(route.reason)
                val reply = try {
                    val partial = StringBuilder()
                    val purpose = when {
                        releasedThisAttempt -> "my_food_label_image"
                        turn.photoPlan != null && turn.apiPhotos().isNotEmpty() -> "my_food_label_image"
                        withhold -> "my_food_label_text"
                        capturing || evidence.any { it.reading.isLabel } -> "my_food_label_image"
                        else -> "my_food"
                    }
                    container.claude.foodReply(sessionToken, route, plan, purpose = purpose,
                        maxTokens = com.piyushdoorwar.ahaarly.core.chat.ReplyLimit.tokens(withPhotos), onComplete = { completedReply ->
                        learning.input += completedReply.inputTokens
                        learning.output += completedReply.outputTokens
                        learning.cacheWrite += completedReply.cacheWrite
                        learning.cacheRead += completedReply.cacheRead
                        learning.promptVersion = completedReply.promptVersion.orEmpty()
                        learning.recordCost(completedReply.model, completedReply.inputTokens, completedReply.outputTokens,
                            completedReply.cacheWrite, completedReply.cacheRead)
                        dao.recordUsage(purpose, route)(completedReply)
                    }) { chunk ->
                        learning.observeText(chunk)
                        val text = partial.append(chunk).toString()
                        update { state -> if (state.id == before.id) state.copy(action = state.action.copy(replyText = text)) else state }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val failure = claudeFailure(e)
                    failure.httpStatus?.let { container.reportUnauthorizedSession(it, sessionToken) }
                    qualityOutcome = "provider_failure"
                    qualityError = failure.reason
                    container.telemetry.recordClaudeError("my_foods", e, failure)
                    if (!lookingAgain && ReplyFailure.needsCredits(failure.reason)) container.requestInsufficientCreditsPrompt()
                    // CL-26: a reply that went silent keeps the text it had already shown (SR-02).
                    failReply(turn.id, failure.reason, claudeError(e).takeIf { ReplyFailure.showsDetail(failure.reason) },
                        _session.value.action.replyText.takeIf { com.piyushdoorwar.ahaarly.claude.stalledReply(e) })
                    return@work
                } finally {
                    container.requestCreditsRefresh()
                }
                if (limit.tryAgain(withPhotos, reply.stopReason)) {
                    // CL-04a: also clears the dropped reply's text; Stop works before the second try.
                    update { state -> if (state.id == before.id) state.copy(action = state.action.copy(replyText = "", status = null)) else state }
                    currentCoroutineContext().ensureActive()
                    continue
                }
                if (reply.stopReason !in setOf("end_turn", "tool_use")) {
                    qualityError = ReplyFailure.fromStop(reply.stopReason)
                    qualityOutcome = if (qualityError == ReplyFailure.REFUSED) "denied" else "unresolved"
                    failReply(turn.id, qualityError)
                    return@work
                }
                val blocks = reply.blocks.map { it.jsonObject }
                val calls = blocks.filter { it["type"]?.jsonPrimitive?.contentOrNull == "tool_use" }
                if ((reply.stopReason == "tool_use") != calls.isNotEmpty()) {
                    learning.validationFailures++
                    qualityOutcome = "invalid"
                    qualityError = ReplyFailure.CORRECTION_LIMIT
                    failReply(turn.id, ReplyFailure.CORRECTION_LIMIT)
                    return@work
                }
                val text = blocks.filter { it["type"]?.jsonPrimitive?.contentOrNull == "text" }
                    .mapNotNull { it["text"]?.jsonPrimitive?.contentOrNull }.joinToString("\n\n")
                // LR-08: one valid explicit tool call adds a separate photo turn. Keep the OCR turn immutable.
                val photoCall = calls.singleOrNull()?.takeIf {
                    it["name"]?.jsonPrimitive?.contentOrNull == RequestPlan.LABEL_PHOTO_TOOL
                }
                val reason = (photoCall?.get("input") as? JsonObject)?.get("reason")?.let {
                    (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                }
                if (photoCall != null && gate.canRequest(reason, turn.textOnlyPhotos().isNotEmpty())) {
                    release(listOf(photoCall), reply.blocks)
                    // Persist the one-shot decision before the request; retry cannot silently release it again.
                    update { state -> state.copy(turns = state.turns.map {
                        if (it.id == turn.id) it.copy(photoFallbackUsed = true) else it
                    }, action = state.action.copy(replyText = "", status = READING_ORIGINAL)) }
                    continue
                }
                // LR-16: every requested file is gone, so there is nothing to send and the app asks for the gap.
                val nothingToRelease = photoCall != null && capturing && gate.canRequest(reason, true)
                // The image may have been withheld by LR-06; app-generated OCR text
                // from a recognized label is also supplied evidence in a logged session.
                val hasPhotoEvidence = before.loggedSeed?.hasLabelRecord == true || requested.any { evidenceTurn ->
                    evidenceTurn.user && evidenceTurn.photos.any(File::isFile) &&
                        hasLoggedLabelEvidence(
                            imageSent = evidenceTurn.apiPhotos().any(File::isFile),
                            withheld = evidenceTurn.withheldPhotos,
                            blocks = evidenceTurn.blocks,
                        )
                }
                val parsed = runCatching {
                    if (nothingToRelease) return@runCatching null
                    if (photoCall != null) throw SkillRejected(listOf(
                        com.piyushdoorwar.ahaarly.core.chat.SkillIssue("label_photo_unavailable", RequestPlan.LABEL_PHOTO_TOOL,
                            "no unused withheld photo remains; ask the user for the missing detail")
                    ))
                    ChatPayload.editorReply(calls, allowIncompleteCapture = capturing || withhold)?.let { drafted ->
                        // MF-19: a food saved from an entry that had a linked drink arrives On.
                        val candidate = if (before.loggedSeed?.linkedDrink == true) drafted.copy(counts_in_hydration = true) else drafted
                        // RSI-06: protect prior label facts on every packaged follow-up, not only
                        // the OCR-withheld path. Apply before validation so omitted fields are restored.
                        val protectCapture = before.captureMode && before.hasProposal &&
                            (before.food.source == MyFoodSource.LABEL_PHOTO || before.labelReader != null ||
                                CaptureQuestions.hasManualNutrition(before.userFacts))
                        val kept = when {
                            before.recheckCapture || protectCapture ->
                                CatalogCapturePolicy.preserveCaptureFollowUp(before.food, candidate, hasPhotoEvidence)
                            else -> candidate
                        }
                        val replacingEstimate = before.foodId == null && before.hasProposal &&
                            before.food.source == MyFoodSource.AI_ESTIMATE &&
                            before.loggedSeed?.permitsIndependentLabel(kept, text, hasPhotoEvidence) == true
                        val validated = if (before.foodId != null || before.hasProposal)
                            validateSavedUpdate(before.food, kept, turn.text, text, replacingEstimate).requireValid()
                        else kept
                        if ((withhold || turn.photoPlan != null && hasTable) && before.hasProposal && !replacingEstimate) {
                            val known = before.food
                            require(known.name == null || folded(known.name) == folded(validated.name.orEmpty())) { "draft_my_food.name: keep the known name" }
                            require(known.brand == null || folded(known.brand) == folded(validated.brand.orEmpty())) { "draft_my_food.brand: keep the known brand" }
                            require(known.size == null || folded(known.size) == folded(validated.size.orEmpty())) { "draft_my_food.size: keep the known pack size" }
                            if (known.nutrients.isNotEmpty()) {
                                val portion = requireNotNull(known.portion) { "Known reference portion is missing" }
                                val unit = requireNotNull(known.unit) { "Known reference unit is missing" }
                                val scaled = validated.scale(portion, unit)
                                require(scaled != null && known.nutrients.all { (key, value) ->
                                    scaled[key]?.let { kotlin.math.abs(it - value) <= 1e-6 } == true
                                }) { "draft_my_food.values: preserve known nutrition and its reference portion" }
                            }
                        }
                        CaptureQuestions.protect(before.food, validated, before.userFacts)
                    }?.also { draft ->
                    val seed = before.loggedSeed ?: return@also
                    // MF-15a: label nutrition has its own reference basis. A conversion
                    // of the old eaten portion is needed only when scaling the old estimate.
                    if (seed.claimsIndependentLabel(draft, text, hasPhotoEvidence)) {
                        val missing = seed.independentLabelProblems(draft)
                        require(missing.isEmpty()) {
                            "Complete the label draft: " + missing.joinToString(", ") +
                                ". Do not ask for the original eaten portion's weight to save independent label values."
                        }
                    }
                    val independentLabel = seed.permitsIndependentLabel(draft, text, hasPhotoEvidence)
                    val errors = seed.problems(draft, independentLabel)
                    require(errors.isEmpty()) { errors.joinToString("; ") }
                    val differences = seed.differences(draft)
                    val hasLabelEvidence = seed.sourceText.any(::mentionsNutritionLabel) || seed.hasLabelRecord || requested.any {
                        it.photos.any(File::isFile) || it.user && mentionsNutritionLabel(it.text)
                    }
                    if (differences.isNotEmpty() && !permitsLabelValues(draft, _session.value.rejectedScaledDraft, differences, text, hasLabelEvidence)) {
                        update { it.copy(rejectedScaledDraft = draft) }
                        val equivalent = draft.equivalent_amount?.let { " (${claudeAmount(it, draft.equivalent_unit)} ${draft.equivalent_unit})" }.orEmpty()
                        throw IllegalArgumentException(differences.entries.joinToString("; ") { (key, expected) ->
                            val unit = NutrientCatalog[key]?.unit?.symbol
                            "$key: expected ${claudeAmount(expected, unit)} for ${draft.claudeServing}$equivalent from " +
                                "${claudeAmount(seed.eaten.nutrients.getValue(key), unit)} $unit per ${seed.eaten.claudeServing}"
                        } + "; If the label is clearer, repeat the draft and name the changed nutrients and the evidence in the reply.")
                    }
                } }
                val problem = parsed.exceptionOrNull()
                if (problem != null) {
                    if (problem !is IllegalArgumentException) throw problem
                    val issues = (problem as? SkillRejected)?.issues.orEmpty()
                    learning.validationFailures++
                    learning.corrections++
                    val decision = correction.reject(route, calls, issues)
                    if (decision.fail || calls.isEmpty()) {
                        qualityOutcome = "invalid"
                        qualityError = ReplyFailure.CORRECTION_LIMIT
                        failReply(turn.id, ReplyFailure.CORRECTION_LIMIT)
                        return@work
                    }
                    if (decision.escalate) {
                        learning.escalations++
                        route = ModelRouting.chat(newPhotos = false, escalation = true)
                    }
                    val content = SkillLimits.errorResult(
                        issues.takeIf { it.isNotEmpty() }?.map { it.readable() } ?: problem.message.orEmpty().split("; "),
                        stop = decision.stop, issues = issues)
                    val result = SkillLimits.results(calls, content, error = true)
                    val now = System.currentTimeMillis()
                    requested += FoodTurn(now, false, "", reply.blocks, hidden = true)
                    requested += FoodTurn(now, true, "", result, hidden = true)
                    update { state -> state.copy(action = state.action.copy(replyText = "", status = "Checking the details…")) }
                    continue
                }
                // LR-14: what the first reply read and the second left empty is kept.
                val proposed = parsed.getOrThrow()?.let { draft -> firstDraft?.let { CatalogCapturePolicy.secondLook(it, draft) } ?: draft }
                val replyTurn = FoodTurn(System.currentTimeMillis(), false, text, reply.blocks,
                    aiModel = reply.model, promptVersion = reply.promptVersion)
                val canLookAgain = capturing && !gate.requested && turn.textOnlyPhotos().isNotEmpty()
                currentCoroutineContext().ensureActive()
                update { state ->
                    val reviewed = proposed?.let { candidate ->
                        val source = when {
                            CaptureQuestions.hasManualNutrition(state.userFacts) -> MyFoodSource.MANUAL
                            state.recheckCapture || state.captureMode || withhold -> candidate.source
                            state.catalogLabelPhoto != null -> MyFoodSource.LABEL_PHOTO
                            candidate.sameProductValues(state.food) -> state.food.source
                            candidate.source == MyFoodSource.LABEL_PHOTO && requested.none { it.photos.isNotEmpty() } ->
                                MyFoodSource.AI_ESTIMATE
                            else -> candidate.source
                        }
                        state.fixedBarcode().applyTo(candidate.copy(source = source,
                            sourceUrl = state.food.sourceUrl.takeIf { source == MyFoodSource.WEB_SEARCH }))
                    }
                    // PK-17: a later identity-only photo or typed answer must not upgrade uncalibrated OCR
                    // or turn unverified nutrition into label evidence.
                    val originalBasis = CaptureQuestions.basis(state.food)
                    val sameNutrition = originalBasis != null && reviewed != null &&
                        state.food.scale(100.0, originalBasis) == reviewed.scale(100.0, originalBasis)
                    val nutritionPhoto = evidence.zip(newPhotos).firstOrNull { (read, _) -> read.reading.isLabel }?.second?.name
                        ?: turn.photos.singleOrNull()?.name?.takeIf {
                            (releasedThisAttempt || turn.apiPhotos().isNotEmpty()) &&
                                CaptureQuestions.gaps(before.food, false).firstOrNull()?.key?.let { key ->
                                    key == "basis" || key.startsWith("per_100.")
                                } == true
                        }
                    val freshLabel = reviewed?.source == MyFoodSource.LABEL_PHOTO && nutritionPhoto != null
                    val readyToShare = when {
                        CaptureQuestions.hasManualNutrition(state.userFacts) -> false
                        proposed == null -> state.catalogLabelReady
                        reviewed?.source != MyFoodSource.LABEL_PHOTO -> false
                        else -> freshLabel || state.catalogLabelReady && sameNutrition
                    }
                    val food = reviewed ?: state.food
                    val lookAgain = canLookAgain && CaptureQuestions.gaps(food, includeBarcode = false).isNotEmpty()
                    // This message only: on a second look its first reply is already stored. Earlier messages stay.
                    val current = requested.drop(completed.size).mapTo(mutableSetOf(turn.id)) { it.id }
                    state.copy(
                        food = food,
                        hasProposal = state.hasProposal || proposed != null,
                        catalogLabelPhoto = if (freshLabel) nutritionPhoto else state.catalogLabelPhoto,
                        catalogLabelReady = readyToShare,
                        labelReader = when {
                            // LR-10: how the table itself reached Claude, whatever else was attached.
                            freshLabel -> if (!releasedThisAttempt && (turn.photoPlan?.filter { it.role == PackPhotoRole.NUTRITION_TABLE }
                                    ?.takeIf { it.isNotEmpty() }?.none { it.attached } ?: withhold)) "claude_text" else "claude_image"
                            else -> state.labelReader
                        },
                        rejectedScaledDraft = if (proposed == null) state.rejectedScaledDraft else null,
                        turns = state.turns.filterNot { it.id in current } +
                            turn.copy(unanswered = false, replyFailure = null, failureDetail = null, stoppedText = null,
                                photoFallbackUsed = gate.requested || lookAgain) +
                            requested.drop(completed.size + 1) + replyTurn,
                        action = if (lookAgain) state.action.copy(replyText = "", slow = false, status = READING_ORIGINAL, secondLook = true)
                            else ChatAction(),
                    )
                }
                if (_session.value.action.secondLook && !lookingAgain) {
                    // LR-14: stored as answered first, so a failure, Stop or a closed app keeps this draft.
                    lookingAgain = true
                    firstDraft = _session.value.food.takeIf { proposed != null }
                    release(calls, reply.blocks, replyTurn)
                    continue
                }
                val needsDetails = proposed != null && (capturing || withhold) &&
                    CaptureQuestions.gaps(_session.value.food, includeBarcode = false).isNotEmpty()
                learning.skill = when {
                    needsDetails || calls.any { it["name"]?.jsonPrimitive?.contentOrNull == ChoiceQuestion.TOOL } -> "my_food_choice"
                    proposed != null -> "my_food_draft"
                    else -> "my_food_reply"
                }
                qualityOutcome = when {
                    needsDetails -> "reply_ready"
                    proposed != null -> "proposal_ready"
                    text.isNotBlank() || calls.isNotEmpty() -> "reply_ready"
                    else -> "unresolved"
                }
                qualityError = ""
                break
            }
            } catch (e: CancellationException) {
                qualityOutcome = "cancelled"
                qualityError = "stopped"
                throw e
            } finally {
                val event = learning.event(qualityOutcome, qualityError).copy(screen = "my_foods")
                // Preserve the existing execution event; link retries by the durable user-turn ID.
                // A complete new draft replaces the prior active receipt; ordinary replies do not.
                try {
                    container.telemetry.recordExecution(event,
                        com.piyushdoorwar.ahaarly.core.telemetry.myFoodTurnLearningKey(turn.id),
                        if (!before.seeding && qualityOutcome == "proposal_ready")
                            com.piyushdoorwar.ahaarly.core.telemetry.myFoodLearningKey(before.id) else null,
                        generation)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { }
            }
        }
    }

    private fun toRequest(index: Int, turn: FoodTurn, earlier: List<File> = emptyList()): JsonObjectMessage {
        val blocks = if (index == 0 && turn.user) {
            turn.blocks.filter { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull != "tool_result" }
        } else turn.blocks
        val images = (earlier + turn.apiPhotos()).distinct().map { file -> buildJsonObject {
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

    private fun work(sending: Boolean = false, pendingSend: PendingSend? = null, status: String? = null, block: suspend () -> Unit) {
        if (_session.value.action.busy) return
        val id = _session.value.id
        val previousRejectedDraft = _session.value.rejectedScaledDraft
        update { it.copy(action = ChatAction(busy = true, sending = sending, status = status, pendingSend = pendingSend)) }
        job = viewModelScope.launch {
            val patience = if (!sending) null else viewModelScope.launch {
                com.piyushdoorwar.ahaarly.core.chat.ReplyPatience.watch(_session.map { it.id == id && it.action.waitingQuietly },
                    onSlow = { update { if (it.id == id) it.copy(action = it.action.copy(slow = true)) else it } },
                    onTurnLimit = { if (_session.value.id == id) endReply(ClaudeErrorReason.INTERRUPTED) })
            }
            try {
                block()
            } catch (e: CancellationException) {
                val stopped = _session.value.action
                if (stopped.stoppedPartial != null && _session.value.id == id) {
                    update { state -> state.copy(turns = state.turns.map { turn ->
                        if (turn.id == stopped.turnId && turn.unanswered) turn.copy(replyFailure = stopped.stopReason,
                            failureDetail = null, stoppedText = stopped.stoppedPartial) else turn
                    }, rejectedScaledDraft = previousRejectedDraft, action = ChatAction()) }
                }
                throw e
            } catch (e: Exception) {
                if (_session.value.id == id) {
                    val turnId = _session.value.action.turnId
                    if (turnId == null) update { it.copy(action = ChatAction(photoNotStored = e is PhotoStorageFull,
                        error = StorageSpace.saveFailure(e, "Couldn't complete that request. Try again."))) }
                    else failReply(turnId, ClaudeErrorReason.OTHER, claudeError(e))
                }
            } finally {
                patience?.cancel()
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
            after.hasProposal != before.hasProposal || after.id != before.id ||
            after.rejectedScaledDraft != before.rejectedScaledDraft || after.catalogLabelPhoto != before.catalogLabelPhoto ||
            after.catalogLabelReady != before.catalogLabelReady || after.catalogBarcode != before.catalogBarcode ||
            after.catalogMiss != before.catalogMiss || after.labelReader != before.labelReader || after.userFacts != before.userFacts) persist(after)
    }
}
