package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import org.junit.Assert.*
import org.junit.Test

class AttachmentCapacityTest {
    @Test fun `DC-09 LK-27 capacity blocks photos but not barcode`() {
        val full = PhotoPolicy.MAX_ATTACHMENTS
        val food = attachmentCapacity(full, true)
        assertFalse(food.canAddPhoto)
        assertTrue(food.canOpen)
        assertEquals("Maximum 4 photos per message. Remove a photo to add another.", food.reason)
        val myFoods = attachmentCapacity(full, false)
        assertFalse(myFoods.canOpen)
        assertEquals(food.reason, myFoods.reason)
        assertFalse(attachmentCapacity(full + 1, false).canAddPhoto)
    }

    @Test fun `DC-09 LK-27 removal clears reason and busy still blocks actions`() {
        for (barcode in listOf(false, true)) {
            val removed = attachmentCapacity(PhotoPolicy.MAX_ATTACHMENTS - 1, barcode)
            assertNull(removed.reason)
            assertTrue(removed.canOpen)
            assertTrue(removed.canAddPhoto)
            val busy = attachmentCapacity(0, barcode, false)
            assertFalse(busy.canAddPhoto)
            assertFalse(busy.canOpen)
            assertFalse(attachmentCapacity(PhotoPolicy.MAX_ATTACHMENTS, barcode, false).canOpen)
        }
    }

    @Test fun `DH-44 Add water stays available at the photo limit`() {
        val full = attachmentCapacity(PhotoPolicy.MAX_ATTACHMENTS, hasBarcode = false, hasWater = true)
        assertTrue(full.canOpen)
        assertFalse(full.canAddPhoto)
        assertFalse(attachmentCapacity(0, hasBarcode = false, enabled = false, hasWater = true).canOpen)
    }
}
