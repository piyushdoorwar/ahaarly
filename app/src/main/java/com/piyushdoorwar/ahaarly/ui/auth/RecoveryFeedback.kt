package com.piyushdoorwar.ahaarly.ui.auth

/** LK-26: pending copy describes the operation, not an account-access receipt. */
enum class RecoveryOperation(val pendingLabel: String) {
    CANCEL_DELETION("Verifying cancellation…"),
    RESTART("Verifying account…"),
    REBIND("Reconnecting data…"),
    CHECK_WAITLIST("Checking…"),
    LEAVE_WAITLIST("Signing out…"),
}

internal fun recoveryActionLabel(idle: String, busy: Boolean, operation: RecoveryOperation?): String =
    if (busy) operation?.pendingLabel ?: "Verifying account…" else idle
