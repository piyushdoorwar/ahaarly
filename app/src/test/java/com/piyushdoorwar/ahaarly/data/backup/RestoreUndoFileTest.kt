package com.piyushdoorwar.ahaarly.data.backup

import com.piyushdoorwar.ahaarly.ui.settings.BackupCounts
import com.piyushdoorwar.ahaarly.ui.settings.BackupUiState
import com.piyushdoorwar.ahaarly.ui.settings.restoreQuestion
import java.io.File
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreUndoFileTest {
    @get:Rule val folder = TemporaryFolder()
    private var time = Instant.parse("2026-12-29T08:00:00Z")
    private val directory by lazy { File(folder.root, "restore-undo") }
    private val undo by lazy { RestoreUndoFile(directory) { time } }

    @Test fun `BK-31 the copy is kept for 7 days`() {
        assertNull(undo.current())
        undo.next().writeText("mine")
        assertNull("Not before the restore ran", undo.current())
        undo.commit()
        assertEquals("mine" to time, undo.current()?.let { it.first.readText() to it.second })
        time += Duration.ofDays(7).minusMillis(1)
        assertTrue(undo.current() != null)
        time += Duration.ofMillis(1)
        assertNull(undo.current())
        assertEquals(0, directory.listFiles().orEmpty().size)
    }

    @Test fun `BK-31 the next restore replaces it and a restore that never ran does not`() {
        undo.next().writeText("first"); undo.commit()
        undo.next().writeText("second"); undo.abandon()
        assertEquals("first", undo.current()?.first?.readText())
        time += Duration.ofHours(1)
        undo.next().writeText("second"); undo.commit()
        assertEquals("second" to time, undo.current()?.let { it.first.readText() to it.second })
        undo.commit()
        assertNull("A restore without a copy leaves no undo", undo.current())
        undo.next().writeText("third"); undo.commit(); undo.clear()
        assertNull(undo.current())
    }

    @Test fun `BK-31 a clock moved back does not keep the copy longer`() {
        undo.next().writeText("mine"); undo.commit()
        time -= Duration.ofDays(1)
        assertNull(undo.current())
    }

    @Test fun `BK-31 the question says when there is an undo, when there is none, and that photos do not come back`() {
        val question = BackupUiState(counts = BackupCounts(1, 1, 0, 1, 0), canExportFirst = true)
        assertTrue(restoreQuestion(question, null).endsWith("You can undo it for 7 days in Settings > Backup, without photos."))
        assertTrue(restoreQuestion(question.restoring().withoutUndo(), null).endsWith("It can't be undone."))
        assertFalse(question.restoring().withoutUndo().busy)
        assertFalse("undo" in restoreQuestion(question.copy(canExportFirst = false), null))
        val undoing = restoreQuestion(question.copy(undoing = time), "Tue, 29 Dec, 13:30")
        assertTrue("from before the restore on Tue, 29 Dec, 13:30. Photos don't come back." in undoing)
    }
}
