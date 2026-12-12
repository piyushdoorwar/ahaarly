package com.piyushdoorwar.ahaarly.data.backup

import java.io.IOException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreCheckpointTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun BK_05a_precommit_failure_keeps_stage_and_rolls_back_installed_files_then_retries() = runBlocking {
        val stage = temporary.newFolder()
        val attachment = File(stage, "staged.jpg").apply { writeText("photo") }
        val installed = File(temporary.root, "installed.jpg")
        var pending = false
        var finished = 0
        suspend fun attempt(fail: Boolean) = completeRestoreAttempt(
            hasPending = { pending }, rollbackFiles = { installed.delete() },
            discardStaging = { stage.deleteRecursively() },
            finish = { finished++; pending = false },
        ) {
            attachment.copyTo(installed)
            if (fail) throw IOException("fixture rollback")
            pending = true
        }
        val error = runCatching { attempt(true) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(attachment.isFile)
        assertFalse(installed.exists())
        assertEquals(0, finished)
        attempt(false)
        assertFalse(stage.exists())
        assertTrue(installed.isFile)
        assertEquals(1, finished)
        assertFalse(pending)
    }

    @Test fun BK_05a_postcommit_failure_requires_recovery_and_never_removes_installed_files() = runBlocking {
        var installs = 0
        var rollbacks = 0
        var discarded = 0
        val error = runCatching {
            completeRestoreAttempt(hasPending = { true }, rollbackFiles = { rollbacks++ },
                discardStaging = { discarded++ }, finish = { throw IOException("preferences unavailable") }) { installs++ }
        }.exceptionOrNull()
        assertTrue(error is RestoreNeedsRecovery)
        assertEquals(1, installs)
        assertEquals(0, rollbacks)
        assertEquals(1, discarded)
    }

    @Test fun BK_05a_commit_exception_with_pending_marker_or_unreadable_marker_is_not_retryable() = runBlocking {
        for (unreadable in listOf(false, true)) {
            var rolledBack = false
            var finished = false
            val error = runCatching {
                completeRestoreAttempt(
                    hasPending = { if (unreadable) throw IOException("marker unavailable") else true },
                    rollbackFiles = { rolledBack = true }, discardStaging = {},
                    finish = { finished = true },
                ) { throw IOException("uncertain commit") }
            }.exceptionOrNull()
            assertTrue(error is RestoreNeedsRecovery)
            assertFalse(rolledBack)
            assertFalse(finished)
        }
    }

    @Test fun BK_05a_cleanup_failure_does_not_obstruct_committed_restore() = runBlocking {
        var finished = false
        completeRestoreAttempt(hasPending = { true }, rollbackFiles = { fail("must not roll back") },
            discardStaging = { throw IOException("cleanup denied") }, finish = { finished = true }) {}
        assertTrue(finished)
    }
}
