package com.piyushdoorwar.ahaarly.ui.components

import com.piyushdoorwar.ahaarly.ui.day.ComposerControl
import com.piyushdoorwar.ahaarly.ui.day.composerControl
import org.junit.Assert.assertEquals
import org.junit.Test

class StateIconTest {
    @Test fun LK_16_composer_uses_one_primary_action() {
        assertEquals(ComposerControl.MIC, composerControl(false, false))
        assertEquals(ComposerControl.SEND, composerControl(true, false))
        assertEquals(ComposerControl.STOP, composerControl(false, true))
        assertEquals(ComposerControl.STOP, composerControl(true, true))
    }

    @Test fun LK_16_motion_respects_platform_and_accessibility() {
        assertEquals(IconMotion.NONE, iconMotion(false, 34))
        assertEquals(IconMotion.FADE, iconMotion(true, 30))
        assertEquals(IconMotion.FADE_SCALE_BLUR, iconMotion(true, 31))
        assertEquals(IconMotion.FADE_SCALE_BLUR, iconMotion(true, 34))
        assertEquals(150, ICON_MOTION_MILLIS)
        assertEquals(0.8f, ICON_TRANSITION_SCALE, 0.00001f)
    }
}
