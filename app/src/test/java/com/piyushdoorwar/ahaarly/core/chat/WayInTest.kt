package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.text.TextLimit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WayInTest {
    @Test fun `NV-18 the shortcuts are Log food, Take photo, Scan barcode and Add water, in that order`() {
        assertEquals(listOf("Log food", "Take photo", "Scan barcode", "Add water"), WayIn.shortcuts.map { it.label })
        for (way in WayIn.entries) assertEquals(way, WayIn.of(way.action))
    }

    @Test fun `SEC-18 an unknown or missing action opens nothing`() {
        for (action in listOf(null, "", "android.intent.action.VIEW", "com.piyushdoorwar.ahaarly.SEND_MESSAGE", "log_food")) assertNull(WayIn.of(action))
    }

    @Test fun `DC-19 shared text joins the draft on a new line and is cut at the composer's limit`() {
        assertEquals("Paneer tikka", SharedIn.text("", " Paneer tikka\n"))
        assertEquals("Two rotis\nPaneer tikka", SharedIn.text("Two rotis ", "Paneer tikka"))
        assertEquals("a kept draft", "Two rotis", SharedIn.text("Two rotis", "  "))
        assertEquals("Two rotis", SharedIn.text("Two rotis", null))
        assertEquals(TextLimit.CHAT, SharedIn.text("Two rotis", "x".repeat(20_000)).length)
        assertTrue(SharedIn.text("Two rotis", "x".repeat(20_000)).startsWith("Two rotis\nx"))
    }

    @Test fun `SEC-17 a shared image has a size limit before it is decoded`() {
        assertTrue(SharedIn.fits(50_000_000, 10_000, 10_000))
        assertFalse(SharedIn.fits(50_000_001, 100, 100))
        assertFalse(SharedIn.fits(1_000, 10_001, 10_000))
        assertFalse("no overflow", SharedIn.fits(1_000, Int.MAX_VALUE, Int.MAX_VALUE))
    }
}
