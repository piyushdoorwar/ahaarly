package com.piyushdoorwar.ahaarly.ui.barcode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarcodeEntryIssueTest {
    @Test fun `LK-27 a typed barcode names why the action is off`() {
        assertEquals("Enter the barcode number.", barcodeEntryIssue("  "))
        for (code in listOf("123", "12345678901", "00000000", "4006381333932"))
            assertEquals(code, "Enter a valid 8, 12, 13 or 14 digit barcode.", barcodeEntryIssue(code))
    }

    @Test fun `LK-27 a valid barcode clears the reason`() {
        assertNull(barcodeEntryIssue("4006381333931"))
        assertNull(barcodeEntryIssue(" 96385074 "))
    }
}
