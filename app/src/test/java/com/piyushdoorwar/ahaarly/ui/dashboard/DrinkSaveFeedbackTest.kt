package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.data.db.afterDrinkLocalCommit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrinkSaveFeedbackTest {
    @Test fun LK_19_DH_16_local_commit_notification_precedes_sync() = runBlocking {
        val events = mutableListOf<String>()
        afterDrinkLocalCommit({ events += "local" }) {
            assertEquals(listOf("local"), events)
            events += "sync"
        }
        assertEquals(listOf("local", "sync"), events)
    }

    @Test fun LK_19_DH_16_sync_failure_does_not_reclassify_a_saved_drink() = runBlocking {
        var action = DrinkAction(busy = true, savingLocally = true)
        assertEquals("Saving drink…", action.status)
        try {
            afterDrinkLocalCommit({ action = action.afterLocalSave() }) {
                assertFalse(action.savingLocally)
                assertTrue(action.locallySaved)
                assertEquals("Finishing drink update…", action.status)
                error("sync failed")
            }
        } catch (_: IllegalStateException) {
            action = action.failed()
        }
        assertFalse(action.busy)
        assertTrue(requireNotNull(action.error).startsWith("Drink saved."))
    }

    @Test fun LK_19_local_failure_returns_to_editable_state() {
        val failed = DrinkAction(busy = true, savingLocally = true).failed()
        assertFalse(failed.busy)
        assertFalse(failed.savingLocally)
        assertFalse(failed.locallySaved)
        assertTrue(requireNotNull(failed.error).startsWith("Couldn't update"))
    }
}
