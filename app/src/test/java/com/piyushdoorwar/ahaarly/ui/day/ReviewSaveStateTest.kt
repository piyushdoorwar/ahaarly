package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSaveStateTest {
    @Test fun LK_19_local_save_is_busy_until_the_local_commit() {
        val saving = ChatAction(busy = true, status = "Saving on this device…")
        assertTrue(saving.savingLocally)
        assertFalse(saving.copy(status = "Syncing…").savingLocally)
    }

    @Test fun LK_19_failure_and_unrelated_actions_do_not_lock_the_review() {
        assertFalse(ChatAction(error = "Couldn't save").savingLocally)
        assertFalse(ChatAction(busy = true, status = "Updating Health Connect…").savingLocally)
        assertFalse(ChatAction(status = "Saving on this device…").savingLocally)
    }
}
