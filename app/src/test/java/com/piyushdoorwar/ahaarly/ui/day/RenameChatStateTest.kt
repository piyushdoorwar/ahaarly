package com.piyushdoorwar.ahaarly.ui.day

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RenameChatStateTest {
    @Test fun MN_03_suggestion_blocks_save_and_edit_until_result() {
        val original = RenameChatState("Old")
        val suggesting = original.beginSuggestion()
        assertTrue(suggesting.busy)
        assertFalse(suggesting.canSave)
        assertEquals(suggesting, suggesting.edit("New").beginSave().beginSuggestion())
        assertEquals("Suggested", suggesting.finishSuggestion("Suggested", null).name)
        val failed = suggesting.finishSuggestion(null, "Offline")
        assertEquals("Old", failed.name)
        assertEquals("Offline", failed.problem)
        assertTrue(failed.canSave)
    }

    @Test fun MN_03_failed_save_retains_title_and_unlocks_retry() {
        val saving = RenameChatState("Edited").beginSave()
        assertTrue(saving.saving)
        assertFalse(saving.canSave)
        assertEquals(saving, saving.beginSave().beginSuggestion().edit("Other"))
        val failed = saving.saveFailed("Try again")
        assertEquals("Edited", failed.name)
        assertEquals("Try again", failed.problem)
        assertTrue(failed.canSave)
        assertNull(failed.beginSave().problem)
        assertFalse(RenameChatState(" ").canSave)
    }

    @Test fun MN_03_persistence_normalizes_and_requires_one_row() = runBlocking {
        val longTitle = "x".repeat(90)
        assertNull(persistChatTitle("  $longTitle  ") {
            assertEquals("x".repeat(80), it)
            1
        })
        assertNotNull(persistChatTitle("Title") { 0 })
        assertNotNull(persistChatTitle("Title") { throw IllegalStateException("disk") })
        assertNotNull(persistChatTitle(" ") { fail("Blank title must not write"); 1 })
        try {
            persistChatTitle("Title") { throw CancellationException("cancel") }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            // Expected.
        }
    }

    @Test fun `LK-27 a blank title explains why Save is off`() {
        val blank = RenameChatState("Old").edit("   ")
        assertFalse(blank.canSave)
        assertEquals(BLANK_TITLE, blank.saveBlocker)
        assertNull(blank.edit("Lunch out").saveBlocker)
        assertNull("busy states show progress, not a fix", RenameChatState("").beginSuggestion().saveBlocker)
        assertNull(RenameChatState("Old").saveBlocker)
    }
}
