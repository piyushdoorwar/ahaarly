package com.piyushdoorwar.ahaarly.ui.day

import android.net.Uri
import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.images.CameraTarget
import java.io.File
import java.time.LocalDate
import java.time.ZonedDateTime

data class ChatSelection(val id: String, val daily: LocalDate? = null, val jump: String? = null, val openReview: String? = null, val openRevision: Long = 0) {
    companion object {
        fun today(day: LocalDate) = ChatSelection(com.piyushdoorwar.ahaarly.core.time.ChatDay.id(day), day)
    }
}

data class DayContent(
    val chatId: String,
    val messages: List<ChatMessage> = emptyList(),
    val entries: List<FoodEntry> = emptyList(),
    val actions: List<ChatActionRow> = emptyList(),
    val drinks: List<DrinkEntry> = emptyList(),
    val loaded: Boolean = false,
)

data class OtherNutrition(val id: String, val name: String, val source: String, val time: ZonedDateTime, val kcal: Double?)

/** HC-19: a record Ahaarly wrote that has no local entry; [entry] recreates it when it can be matched again. */
data class OrphanRecord(val recordId: String, val name: String, val time: ZonedDateTime, val kcal: Double?, val entry: FoodEntry?)

data class ChatDraft(
    val text: String = "",
    val photos: List<File> = emptyList(),
    val dictated: Boolean = false,
    val remainingPhotos: List<File> = emptyList(),
    val referenceText: String = "",
    /** FR-07: the unanswered message this draft corrects; it is removed when the draft is sent. */
    val replaces: String? = null,
    /** FU-08: the logged entries this message is about; the composer shows only their title. */
    val change: ChangeReply? = null,
) {
    val allPhotos: List<File> get() = photos + remainingPhotos

    // RSI-06: keep the selected evidence isolated, never discard the other staged photos.
    internal fun selectEvidence(indices: List<Int>): ChatDraft {
        require(indices.isNotEmpty() && indices.distinct().size == indices.size && indices.all { it in photos.indices })
        return copy(
            text = "",
            dictated = false,
            photos = photos.filterIndexed { index, _ -> index in indices },
            remainingPhotos = photos.filterIndexed { index, _ -> index !in indices } + remainingPhotos,
            referenceText = listOf(referenceText, text).filter(String::isNotBlank).distinct().joinToString("\n"),
        )
    }

    internal fun restoreEvidence(): ChatDraft = copy(
        text = "",
        dictated = false,
        photos = allPhotos,
        remainingPhotos = emptyList(),
        referenceText = listOf(referenceText, text).filter(String::isNotBlank).distinct().joinToString("\n"),
    )

    // Subsequent products need their own text/portion; never replay the first product's message.
    internal fun afterCommitted(): ChatDraft? =
        remainingPhotos.takeIf { it.isNotEmpty() }?.let { ChatDraft(photos = it, referenceText = referenceText) }
}

data class ChatAction(
    val busy: Boolean = false,
    val sending: Boolean = false,
    val error: String? = null,
    val replyText: String = "",
    val status: String? = null,
    val turnId: String? = null,
    val stoppedPartial: String? = null,
    /** CL-26: why the turn is ending; a reply I stop myself is `stopped`. */
    val stopReason: String = ReplyFailure.STOPPED,
    /** CL-26: the turn has shown neither text nor a named step for 15 seconds. */
    val slow: Boolean = false,
    val pendingSend: PendingSend? = null,
    val labelHint: String? = null,
    val planActionId: String? = null,
    val planMealIndex: Int? = null,
    val planGenerationChatId: String? = null,
    val preferenceActionId: String? = null,
    val preferenceDismissing: Boolean = false,
    /** QR-02: the phone could not store a photo; the text can still go without it. */
    val photoNotStored: Boolean = false,
    /** CF-24: the Select food card being saved; it shows the progress and the error itself. */
    val cardMessageId: String? = null,
    /** CF-22: an amount chip is being stored. The card itself shows the result, so the thread shows no status line. */
    val changingAmount: Boolean = false,
    /** LR-14: the first reply is stored but not shown while its text-only photos are read. */
    val secondLook: Boolean = false,
    /** LR-18: set while a capture session's message is worked on; the checklist shows it. */
    val capture: com.piyushdoorwar.ahaarly.core.barcode.CaptureWork? = null,
) {
    /** CF-24: the thread's own status line would repeat what that card says. Syncing afterwards is the thread's. */
    internal val shownOnCard: Boolean get() = cardMessageId != null && (savingLocally || error != null)

    val canStopReply: Boolean get() = busy && sending && turnId != null && stoppedPartial == null
    internal val savingLocally: Boolean get() = busy && status == "Saving on this device…"
    internal val waitingQuietly: Boolean get() = canStopReply && replyText.isEmpty() && status == null
    internal fun stoppingReply(reason: String = ReplyFailure.STOPPED): ChatAction =
        copy(stoppedPartial = replyText, stopReason = reason, status = "Stopping reply…")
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
    fun sendWithoutPhoto()
    fun stopReply()
    /** FU-08: only the food chat attaches entries. */
    fun removeChange() = Unit
}
