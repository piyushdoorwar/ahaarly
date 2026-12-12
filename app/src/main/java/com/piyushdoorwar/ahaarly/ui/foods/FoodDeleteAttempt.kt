package com.piyushdoorwar.ahaarly.ui.foods

import kotlinx.coroutines.CancellationException

/** MF-16 / LK-19: one confirmed local deletion, with a stable target across recomposition. */
internal data class FoodDeleteAttempt(
    val id: String,
    val label: String,
    val deleting: Boolean = false,
    val deleted: Boolean = false,
    val error: String? = null,
) {
    fun begin(requestedId: String): FoodDeleteAttempt? =
        if (requestedId != id || deleting || deleted) null else copy(deleting = true, error = null)

    fun canDismiss(requestedId: String): Boolean = requestedId == id && !deleting

    suspend fun execute(delete: suspend (String) -> Unit): FoodDeleteAttempt {
        check(deleting && !deleted)
        return try {
            delete(id)
            copy(deleting = false, deleted = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            copy(deleting = false, error = "Couldn't delete the food. Try again.")
        }
    }
}
