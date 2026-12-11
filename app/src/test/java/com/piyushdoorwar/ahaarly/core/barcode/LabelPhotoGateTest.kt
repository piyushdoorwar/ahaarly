package com.piyushdoorwar.ahaarly.core.barcode

import org.junit.Assert.*
import org.junit.Test

class LabelPhotoGateTest {
    @Test fun `LR-06 OCR-only turns never replay their original images`() {
        val photos = listOf("invented-label.jpg")
        assertTrue(LabelPhotoGate(true).apiPhotos(photos).isEmpty())
        assertTrue(LabelPhotoGate(true, true).apiPhotos(photos).isEmpty())
        assertEquals(photos, LabelPhotoGate(false).apiPhotos(photos))
    }

    @Test fun `LR-08 only a valid first request releases withheld evidence`() {
        val gate = LabelPhotoGate(true)
        assertTrue(gate.canRequest("Columns unclear", true))
        assertFalse(gate.canRequest("", true))
        assertFalse(gate.canRequest(null, true))
        assertFalse(gate.canRequest("Unclear", false))
        assertFalse(gate.copy(requested = true).canRequest("Unclear", true))
        assertFalse(LabelPhotoGate(false).canRequest("Unclear", true))
    }
}
