package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.health.HealthConnectBusy
import com.piyushdoorwar.ahaarly.core.health.NutritionRetryOperation
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import java.time.LocalDate

/** LK-20/24/26: feedback is scoped to reviewed retry targets, not a network call returning. */
internal data class LogRetryTarget(val id: String, val version: Long, val operation: NutritionRetryOperation) {
    companion object {
        fun from(row: FoodEntry): LogRetryTarget? =
            NutritionRetrySelection.operation(row.status)?.let { LogRetryTarget(row.id, row.hc_version, it) }
    }
    fun completed(current: FoodEntry?): Boolean = when (operation) {
        NutritionRetryOperation.DELETE -> current == null
        NutritionRetryOperation.WRITE -> current?.let { it.id == id && it.hc_version == version && it.status == "synced" } == true
    }
}
internal data class FoodLogRetryFeedback(
    val day: LocalDate,
    val targets: List<LogRetryTarget>,
    val all: Boolean = false,
    val remaining: Int? = null,
    val uncertain: Boolean = false,
    /** HC-22: Health Connect said not now; what is left waits. */
    val busy: Boolean = false,
) {
    val pending: Boolean get() = remaining == null && !uncertain
    val failed: Boolean get() = uncertain || (remaining ?: 0) > 0
    fun writing(id: String): Boolean = pending && targets.any { it.id == id && it.operation == NutritionRetryOperation.WRITE }
    fun removing(id: String): Boolean = pending && targets.any { it.id == id && it.operation == NutritionRetryOperation.DELETE }
    fun finish(current: Map<String, FoodEntry?>): FoodLogRetryFeedback =
        copy(remaining = targets.count { !current.containsKey(it.id) || !it.completed(current[it.id]) },
            busy = targets.any { current[it.id]?.sync_error == HealthConnectBusy.MESSAGE })
    fun interrupted() = copy(uncertain = true)
    val message: String get() = when {
        uncertain -> "Couldn't verify the retry result. Check the remaining entries before retrying."
        pending -> if (all) "Updating Health Connect…" else if (targets.singleOrNull()?.operation == NutritionRetryOperation.DELETE)
            "Removing from Health Connect…" else "Retrying Health Connect sync…"
        targets.isEmpty() -> "Nothing to retry."
        remaining == 0 -> if (!all && targets.singleOrNull()?.operation == NutritionRetryOperation.DELETE)
            "Removed from Health Connect." else "Health Connect updated."
        busy -> HealthConnectBusy.MESSAGE + if (all) " $remaining ${if (remaining == 1) "entry is" else "entries are"} left." else ""
        remaining == 1 -> "1 entry still needs attention."
        else -> "$remaining entries still need attention."
    }
}

/** An interrupted confirmed row is locally saved, not necessarily being written right now. */
internal fun logSyncPending(status: String, retrying: Boolean, saving: Boolean): Boolean =
    retrying || status == "confirmed" && saving
