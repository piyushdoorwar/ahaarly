package com.piyushdoorwar.ahaarly.core.privacy

import com.piyushdoorwar.ahaarly.data.prefs.Settings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentsPreviewTest {
    @Test fun `ST-27 hide app preview is On by default and blanks the recents thumbnail`() {
        assertTrue(RecentsPreview.HIDE_BY_DEFAULT)
        assertTrue(Settings(photoDays = 7).hideRecentsPreview)
        assertFalse(RecentsPreview.screenshotEnabled(Settings(photoDays = 7).hideRecentsPreview))
    }

    @Test fun `ST-27 off restores the thumbnail`() {
        assertTrue(RecentsPreview.screenshotEnabled(hidePreview = false))
    }
}
