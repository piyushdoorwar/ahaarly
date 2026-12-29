package com.piyushdoorwar.ahaarly.data

import android.net.Uri
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** DC-19: what another app shared, before any of it is read. [refused]: a file that isn't one we may read. */
internal data class SharedItems(val text: String?, val images: List<Uri>, val refused: Boolean = false)

/** DC-19: shared items, copied at once and kept until today's chat can open and take them. */
internal class SharedInbox(private val copy: suspend (Uri) -> File) {
    class Item(val text: String?, val photos: List<File>, val leftOut: Boolean, val unreadable: Boolean)

    private val lock = Mutex()
    private var items = emptyList<Item>()
    private val _waiting = MutableStateFlow(false)
    val waiting = _waiting.asStateFlow()

    suspend fun receive(shared: SharedItems) = lock.withLock {
        var unreadable = shared.refused
        val photos = shared.images.take(PhotoPolicy.MAX_ATTACHMENTS).mapNotNull { uri ->
            try { copy(uri) } catch (e: CancellationException) { throw e } catch (_: Exception) { unreadable = true; null }
        }
        synchronized(this) { items = items + Item(shared.text, photos, shared.images.size > PhotoPolicy.MAX_ATTACHMENTS, unreadable) }
        _waiting.value = true
    }

    fun take(): List<Item> = synchronized(this) { items.also { items = emptyList(); _waiting.value = false } }

    /** Runs a clean-up of staged photos that keeps the ones still waiting here, given by name. */
    suspend fun keepWhile(cleanUp: suspend (Set<String>) -> Unit) = lock.withLock {
        cleanUp(synchronized(this) { items.flatMap { it.photos }.map(File::getName).toSet() })
    }
}
