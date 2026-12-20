package com.piyushdoorwar.ahaarly.ui.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class VoucherTermsLayoutTest {
    private fun source(): String {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/settings/VoucherRedemptionScreen.kt"
        return listOf(File(relative), File("app", relative)).first { it.isFile }.readText()
    }

    @Test fun `HA-70b the Terms box, label and Read link share one panel with a 12dp gap`() {
        val terms = source().substringAfter("SettingsSection(\"Updated Terms of Service\"")
        assertTrue(terms.contains("colors.surfaceRaised, MaterialTheme.shapes.large"))
        assertTrue(terms.contains("heightIn(min = 48.dp)"))
        assertTrue(terms.contains("horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)"))
        assertTrue(terms.contains(".size(24.dp)"))
        assertTrue(terms.contains("modifier = Modifier.padding(start = 24.dp)"))
        // The link sits after the checkbox row inside the same panel.
        assertTrue(terms.indexOf("I agree to the updated Terms of Service") < terms.indexOf("Read the updated Terms of Service"))
    }
}
