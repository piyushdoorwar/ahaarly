package com.piyushdoorwar.ahaarly.ui.day

import java.time.LocalDate
import kotlinx.coroutines.CancellationException

internal enum class OrphanRecoveryKind(val progress: String) {
    RESTORE("Adding back to my log…"),
    REMOVE("Removing from Health Connect…"),
}

internal data class OrphanRecoveryFailure(val message: String, val stale: Boolean = false)

internal class StaleOrphanRecovery : IllegalStateException()
internal class OrphanRecoveryUnavailable : IllegalStateException()

/** FL-18: retain a single reviewed target through an asynchronous operation. */
internal data class OrphanRecoveryAttempt(
    val day: LocalDate,
    val record: OrphanRecord,
    val kind: OrphanRecoveryKind,
    val busy: Boolean = false,
    val error: String? = null,
    val stale: Boolean = false,
) {
    val canStart get() = !busy && !stale
    fun matches(day: LocalDate, recordId: String) = this.day == day && record.recordId == recordId
    fun begin(): OrphanRecoveryAttempt? = if (canStart) copy(busy = true, error = null) else null
    fun failed(failure: OrphanRecoveryFailure) = copy(busy = false, error = failure.message, stale = failure.stale)
}

internal fun matchesOrphanTarget(reviewed: OrphanRecord, recordId: String, clientId: String?,
    ownRecord: Boolean, localExists: Boolean): Boolean =
    ownRecord && !localExists && reviewed.recordId == recordId && reviewed.entry?.id == clientId

internal suspend fun executeOrphanRecovery(kind: OrphanRecoveryKind, operation: suspend () -> Unit): OrphanRecoveryFailure? =
    try {
        operation()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: StaleOrphanRecovery) {
        OrphanRecoveryFailure("This record is no longer an orphan or has changed. Review the refreshed list.", stale = true)
    } catch (_: OrphanRecoveryUnavailable) {
        OrphanRecoveryFailure("Open this food day and try again.")
    } catch (_: SecurityException) {
        OrphanRecoveryFailure("Health Connect permission not granted. Check permissions and try again.")
    } catch (_: Exception) {
        OrphanRecoveryFailure(if (kind == OrphanRecoveryKind.RESTORE)
            "Couldn't add the record back to your log. Try again."
        else "Couldn't remove the record from Health Connect. Try again.")
    }
