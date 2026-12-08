package com.piyushdoorwar.ahaarly.data.prefs

import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.io.File
import java.io.IOException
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
) {
    val photoNames: Set<String> get() = (draftPhotos + turns.flatMap { it.photos }).toSet()
    val unfinished: Boolean get() = turns.isNotEmpty() || draftText.isNotBlank() || draftPhotos.isNotEmpty()
}

class FoodSessionStore(directory: File) {
    private val file = File(directory, "my-food-session.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): SavedFoodSession? = try {
        if (file.isFile) json.decodeFromString<SavedFoodSession>(file.readText()).takeIf { it.unfinished } else null
    } catch (_: Exception) {
        null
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
