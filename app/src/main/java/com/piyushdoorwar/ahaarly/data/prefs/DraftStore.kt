package com.piyushdoorwar.ahaarly.data.prefs

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** DC-17: one chat's unsent draft as saved on the device; photos are file names in the staging folder. */
@Serializable
data class SavedDraft(val text: String = "", val photos: List<String> = emptyList(), val dictated: Boolean = false,
    val remainingPhotos: List<String> = emptyList(), val referenceText: String = "",
    val replaces: String? = null,
    /** DC-20: the entries Change... attached. */
    val change: com.piyushdoorwar.ahaarly.core.chat.ChangeReply? = null)

/**
 * DC-17: unsent chat drafts survive the app being ended in the background. The file holds no API key
 * or session data and is excluded from Android backup with the rest of app storage (ST-03).
 */
class DraftStore(directory: File) {
    private val file = File(directory, "chat-drafts.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): Map<String, SavedDraft> = try {
        if (file.isFile) json.decodeFromString<Map<String, SavedDraft>>(file.readText()) else emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    /** Writes through a temporary file so a crash mid-write never leaves a broken draft file. */
    @Synchronized
    fun save(drafts: Map<String, SavedDraft>) {
        val nonEmpty = drafts.filterValues { it.text.isNotBlank() || it.photos.isNotEmpty() || it.remainingPhotos.isNotEmpty() || it.change != null }
        if (nonEmpty.isEmpty()) {
            file.delete()
            return
        }
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(json.encodeToString(nonEmpty))
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("Couldn't save the chat draft")
        }
    }
}
