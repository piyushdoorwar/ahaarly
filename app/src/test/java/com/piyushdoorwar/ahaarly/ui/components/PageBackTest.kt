package com.piyushdoorwar.ahaarly.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageBackTest {
    private val root = listOf(File("src/main"), File("app/src/main")).first(File::isDirectory)
    private val files = root.resolve("java").walkTopDown().filter { it.extension == "kt" }.toList()

    @Test fun `NB-03 pages handle back through the shared predictive handler`() {
        // Setup is one page with its own steps, and the barcode dialog's window takes back itself.
        val allowed = setOf("OnboardingScreen.kt", "BarcodeNudge.kt")
        val direct = files.filter { Regex("(?<![A-Za-z])BackHandler[ (]").containsMatchIn(it.readText()) }.map { it.name }.toSet()
        assertEquals(allowed, direct)
        assertTrue("enableOnBackInvokedCallback=\"false\"" !in root.resolve("AndroidManifest.xml").readText())
    }

    @Test fun `NB-06 no page swallows back without a reason`() {
        listOf("BackupScreen.kt" to "WAIT_FOR_BACKUP", "BuyCreditsScreen.kt" to "WAIT_FOR_PURCHASE",
            "VoucherRedemptionScreen.kt" to "WAIT_FOR_VOUCHER", "MyFoodsScreen.kt" to "WAIT_FOR_SAVE",
            "ProfileScreen.kt" to "WAIT_FOR_SAVE", "MainActivity.kt" to "WAIT_FOR_REPLY").forEach { (file, reason) ->
            assertTrue("$file says why", reason in files.single { it.name == file }.readText())
        }
    }

    @Test fun `NB-10 the opener is kept until its page shows again`() {
        val page = PageReturn()
        page.opener = "Backup"
        page.opener = "Usage"
        assertEquals("Usage", page.opener)
    }
}
