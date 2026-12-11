package com.piyushdoorwar.ahaarly.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPolicyTest {
    @Test fun LK_17_only_focused_foreground_motion_is_permitted() {
        assertTrue(motionPermitted(true, true, false))
        assertFalse(motionPermitted(true, false, false))
        assertFalse(motionPermitted(true, true, true))
        assertFalse(motionPermitted(true, false, true))
    }

    @Test fun LK_17_system_reduced_motion_overrides_focus() {
        assertFalse(motionPermitted(false, true, false))
        assertFalse(motionPermitted(false, false, true))
    }
}
