package com.piyushdoorwar.ahaarly.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainThreadCheckTest {
    private fun frame(name: String) = StackTraceElement(name, "read", "File.kt", 7)

    @Test fun `QR-11 a violation names the innermost place in our code, or nothing`() {
        assertEquals("data.images.PhotoStore.read:7", MainThreadCheck.place(arrayOf(frame("java.io.File"),
            frame("com.piyushdoorwar.ahaarly.data.images.PhotoStore"), frame("com.piyushdoorwar.ahaarly.MainActivity"))))
        assertNull(MainThreadCheck.place(arrayOf(frame("java.io.File"), frame("android.app.Activity"))))
        assertNull(MainThreadCheck.place(arrayOf(StackTraceElement("android.app.ContextImpl", "ensurePrivateDirExists", "ContextImpl.java", 9),
            frame("com.piyushdoorwar.ahaarly.data.images.PhotoStore"))))
    }
}
