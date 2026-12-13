package com.piyushdoorwar.ahaarly.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Test

class RecoveryFeedbackTest {
    @Test fun GA_L6_LK_26_pending_labels_never_claim_account_access() {
        assertEquals("Verifying cancellation…", recoveryActionLabel("Cancel request", true, RecoveryOperation.CANCEL_DELETION))
        assertEquals("Verifying account…", recoveryActionLabel("Start a new account", true, RecoveryOperation.RESTART))
        assertEquals("Reconnecting data…", recoveryActionLabel("Keep this phone's data", true, RecoveryOperation.REBIND))
        assertEquals("Cancel request", recoveryActionLabel("Cancel request", false, RecoveryOperation.CANCEL_DELETION))
        assertEquals("Verifying account…", recoveryActionLabel("Cancel request", true, null))
        assertEquals("Checking…", RecoveryOperation.CHECK_WAITLIST.pendingLabel)
        assertEquals("Signing out…", RecoveryOperation.LEAVE_WAITLIST.pendingLabel)
    }
}
