package com.piyushdoorwar.ahaarly.data.prefs

import com.piyushdoorwar.ahaarly.core.barcode.CaptureRow
import com.piyushdoorwar.ahaarly.core.barcode.PackPhotoUse
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.LoggedFoodSeed
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSave
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Spec 13 (MF-Q11): one saved turn of the temporary My Foods chat; photos are staging file names. */
@Serializable
data class SavedFoodTurn(
    val sentAt: Long,
    val user: Boolean,
    val text: String,
    val blocks: String,
    val photos: List<String> = emptyList(),
    val hidden: Boolean = false,
    val id: String? = null,
    val unanswered: Boolean = false,
    val replyFailure: String? = null,
    val stoppedText: String? = null,
    val aiModel: String? = null,
    val promptVersion: String? = null,
    val reported: Boolean = false,
    val localOnly: Boolean = false,
    val withheldPhotos: Boolean = false,
    val photoFallbackUsed: Boolean = false,
    val photoPlan: List<PackPhotoUse>? = null,
    val phoneRead: Set<CaptureRow> = emptySet(),
)

/** Spec 13 (MF-Q11): an unfinished My Foods session, kept until Save or Discard. */
@Serializable
data class SavedFoodSession(
    val id: String,
    val foodId: String? = null,
    val draftText: String = "",
    val draftPhotos: List<String> = emptyList(),
    val turns: List<SavedFoodTurn> = emptyList(),
    val food: MyFood = MyFood(),
    val hasProposal: Boolean = false,
    val loggedSeed: LoggedFoodSeed? = null,
    val rejectedScaledDraft: MyFood? = null,
    val catalogBarcode: String? = null,
    val catalogLabelPhoto: String? = null,
    val catalogLabelReady: Boolean = catalogLabelPhoto != null,
    val seeding: Boolean = false,
    val catalogMiss: Boolean = false,
    val labelReader: String? = null,
    val userFacts: Set<String> = emptySet(),
    val remainingPhotos: List<String> = emptyList(),
    val referenceText: String = "",
    val replaces: String? = null,
) {
    val photoNames: Set<String> get() = (draftPhotos + remainingPhotos + turns.flatMap { it.photos }).toSet()
    val unfinished: Boolean get() = turns.isNotEmpty() || draftText.isNotBlank() || draftPhotos.isNotEmpty() || remainingPhotos.isNotEmpty() || loggedSeed != null ||
        catalogBarcode != null
}

class FoodSessionStore(directory: File) {
    companion object {
        // One slot per installation, shared by the Day Chat and My Foods view models.
        // Callers hold this mutex across read, checkpoint, Room transaction and cleanup.
        internal val reviewedSaveMutex = Mutex()
        private val _reviewedSaveChanges = MutableStateFlow(0L)
        internal val reviewedSaveChanges = _reviewedSaveChanges.asStateFlow()
    }
    private val file = File(directory, "my-food-session.json")
    private val reviewedSaveFile = File(directory, "my-food-reviewed-save.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): SavedFoodSession? = try {
        if (file.isFile) json.decodeFromString<SavedFoodSession>(file.readText()).restoreUnanswered()
            .takeIf { it.unfinished } else null
    } catch (_: Exception) {
        null
    }

    private fun SavedFoodSession.restoreUnanswered(): SavedFoodSession {
        // Older files could end with an unanswered user turn followed by hidden correction blocks.
        val last = turns.indexOfLast { !it.hidden }
        val turn = turns.getOrNull(last) ?: return this
        if (!turn.user || turn.id != null) return this
        return copy(turns = turns.take(last) + turn.copy(unanswered = true))
    }

    // Separate slot: a manual editor can have an interrupted save while an AI draft
    // remains unfinished. Both stay in the same app-private, non-backed-up storage.
    @Synchronized
    internal fun loadReviewedSave(): ReviewedFoodSave? =
        if (reviewedSaveFile.isFile) json.decodeFromString<ReviewedFoodSave>(reviewedSaveFile.readText()) else null

    @Synchronized
    internal fun saveReviewedSave(review: ReviewedFoodSave?) {
        if (review == null) {
            if (reviewedSaveFile.exists() && !reviewedSaveFile.delete())
                throw IOException("Couldn't clear the reviewed save")
            _reviewedSaveChanges.update { it + 1 }
            return
        }
        val temp = File(reviewedSaveFile.parentFile, reviewedSaveFile.name + ".tmp")
        // Flush the exact reviewed payload before the Room transaction may begin.
        temp.outputStream().use { stream ->
            stream.write(json.encodeToString(review).toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        if (!temp.renameTo(reviewedSaveFile)) {
            temp.delete()
            throw IOException("Couldn't persist the reviewed save")
        }
        _reviewedSaveChanges.update { it + 1 }
    }

    /** Rotate only after the matching reviewed save is known committed. A retry of
     * the old receipt cannot clear the independent successor session. */
    @Synchronized
    internal fun finishSessionIf(id: String): SavedFoodSession? {
        val saved = load()?.takeIf { it.id == id } ?: return null
        val next = saved.remainingPhotos.distinct().filterNot { it in saved.draftPhotos || saved.turns.any { turn -> it in turn.photos } }
        if (next.isEmpty()) {
            if (file.exists() && !file.delete()) throw IOException("Couldn't clear the matching food session")
        } else {
            save(SavedFoodSession(id = com.piyushdoorwar.ahaarly.core.model.RecordIds.new(),
                draftPhotos = next, referenceText = saved.referenceText))
        }
        // Only the consumed evidence may be deleted by the caller.
        return saved.copy(remainingPhotos = emptyList())
    }

    @Synchronized
    internal fun clearSessionIf(id: String): SavedFoodSession? {
        val saved = load()?.takeIf { it.id == id } ?: return null
        if (file.exists() && !file.delete()) throw IOException("Couldn't clear the matching food session")
        return saved
    }

    @Synchronized
    fun save(session: SavedFoodSession?) {
        if (session == null || !session.unfinished) {
            file.delete()
            return
        }
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(json.encodeToString(session))
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("Couldn't save the My Foods session")
        }
    }
}
