package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.TransitionKind
import com.piyushdoorwar.ahaarly.ui.components.pressedScale
import com.piyushdoorwar.ahaarly.ui.components.transitionKind
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoMotionTest {
    @Test fun `LK-70 the shutter scales to 0_9 while pressed`() {
        assertEquals(0.9f, pressedScale(pressed = true, enabled = true, motion = true, held = AhaarlyMotion.SHUTTER_SCALE))
    }

    @Test fun `LK-71 a drag past a third of the screen closes the viewer and fades the backdrop`() {
        assertFalse(viewerDismisses(drag = 300f, height = 1200f))
        assertTrue(viewerDismisses(drag = 401f, height = 1200f))
        assertTrue(viewerDismisses(drag = -401f, height = 1200f))
        assertEquals(0.75f, viewerBackdrop(drag = 300f, height = 1200f))
        assertEquals(1f, viewerBackdrop(drag = 0f, height = 1200f))
    }

    @Test fun `LK-82 the reduced-motion and low-RAM flags select the fallback transitions`() {
        assertEquals(TransitionKind.NONE, transitionKind(motion = false, lowRam = false, sdk = 36))
        assertEquals(TransitionKind.NONE, transitionKind(motion = false, lowRam = true, sdk = 36))
        assertEquals(TransitionKind.FADE, transitionKind(motion = true, lowRam = true, sdk = 36))
        assertEquals(TransitionKind.FADE, transitionKind(motion = true, lowRam = false, sdk = 30))
        assertEquals(TransitionKind.SHARED, transitionKind(motion = true, lowRam = false, sdk = 36))
    }
}
