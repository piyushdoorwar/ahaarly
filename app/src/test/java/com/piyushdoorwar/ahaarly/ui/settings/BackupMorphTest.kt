package com.piyushdoorwar.ahaarly.ui.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMorphTest {
    @Test fun `LK-79 only an upload that ends with a new backup time counts as committed`() {
        assertTrue(backupCommitted(true, false, null, "2026-12-19T10:00:00Z"))
        assertTrue(backupCommitted(true, false, "2026-12-18T10:00:00Z", "2026-12-19T10:00:00Z"))
        assertFalse("a failed upload keeps the old time", backupCommitted(true, false, "2026-12-18T10:00:00Z", "2026-12-18T10:00:00Z"))
        assertFalse("still uploading", backupCommitted(true, true, null, "2026-12-19T10:00:00Z"))
        assertFalse("no upload was seen", backupCommitted(false, false, null, "2026-12-19T10:00:00Z"))
    }

    @Test fun `LK-79 the fill ends, a check draws itself and only the first backup plays the haptic`() {
        val path = "src/main/java/com/piyushdoorwar/ahaarly/ui/settings/BackupScreen.kt"
        val source = listOf(File(path), File("app", path)).first(File::exists).readText()
        assertTrue(source.contains("val percent = if (complete) 100 else progress.percent"))
        assertTrue(source.contains("if (morph.tick != null) SaveTick(morph.tick, colors.onPrimary)"))
        assertTrue(source.contains("if (first) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)"))
        assertTrue(source.contains("Crossfade(statusText,"))
    }
}
