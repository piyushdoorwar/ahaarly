package com.piyushdoorwar.ahaarly.ui.components

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CloseAtEndTest {
    private fun source(path: String) = listOf(File("src/main/java/com/piyushdoorwar/ahaarly/ui/$path"),
        File("app/src/main/java/com/piyushdoorwar/ahaarly/ui/$path")).first { it.isFile }.readText()

    @Test fun `UC-38 close follows the title and the header actions, and ends the photo viewer`() {
        val header = source("components/BrandControls.kt")
        assertTrue(header.indexOf("content = actions)") < header.indexOf("HeaderIcon(AppIcons.close"))
        assertTrue(source("day/PhotoViewer.kt").contains("onClick = ::close, modifier = Modifier.align(Alignment.TopEnd)"))
    }
}
