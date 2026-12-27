package com.piyushdoorwar.ahaarly.core.look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowShapeTest {
    @Test fun `NV-17 rail or bar follows the window's width`() {
        assertEquals(WindowShape(rail = false, short = false), WindowShape.of(360f, 640f))
        assertEquals(WindowShape(rail = false, short = false), WindowShape.of(599.9f, 900f))
        assertEquals(WindowShape(rail = true, short = false), WindowShape.of(600f, 960f))
        assertEquals(WindowShape(rail = true, short = false), WindowShape.of(960f, 600f))
        assertEquals(WindowShape(rail = true, short = false), WindowShape.of(840f, 1180f))
    }

    @Test fun `NV-17 a phone on its side and a small split are short`() {
        assertEquals(WindowShape(rail = true, short = true), WindowShape.of(640f, 360f))
        assertEquals(WindowShape(rail = false, short = true), WindowShape.of(412f, 400f))
        assertEquals(WindowShape(rail = false, short = false), WindowShape.of(412f, 480f))
    }

    @Test fun `NV-17 a size that is not known yet is an ordinary phone`() {
        assertEquals(WindowShape(), WindowShape.of(0f, 0f))
    }

    @Test fun `NV-17 the camera view leaves room for its shutter`() {
        // As before on phones: a 328dp wide view is 246dp high and still fits.
        assertTrue(viewfinderMaxHeight(640f, 640f * 0.68f, short = false) >= 246f)
        // A tablet on its side: the view, title, paddings and shutter fit the sheet.
        assertTrue(viewfinderMaxHeight(600f, 600f * 0.68f, short = false) + 160f <= 600f * 0.68f)
        assertEquals(224f, viewfinderMaxHeight(360f, 360f, short = true))
        assertEquals(96f, viewfinderMaxHeight(200f, 200f, short = true))
    }

    @Test fun `NV-17 a fixed part scrolls where the page has no room for it`() {
        assertEquals(false, WindowShape.fixedPartScrolls(0f, 1f))
        assertEquals(false, WindowShape.fixedPartScrolls(700f, 1f))
        assertEquals(true, WindowShape.fixedPartScrolls(300f, 1f))
        assertEquals(true, WindowShape.fixedPartScrolls(700f, 1.3f))
        assertEquals(false, WindowShape.fixedPartScrolls(700f, 0.85f))
    }
}
