package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.StaleLogRemoval
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import kotlinx.coroutines.CancellationException

/** FL-17, FL-19: a removal that could not be saved on the phone says why in the message bar; the entry stays. */
internal suspend fun executeLogRemoval(onLocalFailure: (String) -> Unit, remove: suspend () -> Unit) {
    try {
        remove()
    } catch (e: CancellationException) {
        throw e
    } catch (_: StaleLogRemoval) {
        onLocalFailure("This entry changed, so it wasn't removed. Check it and try again.")
    } catch (e: Exception) {
        onLocalFailure(StorageSpace.saveFailure(e, "Couldn't remove the entry on this device. Try again."))
    }
}
