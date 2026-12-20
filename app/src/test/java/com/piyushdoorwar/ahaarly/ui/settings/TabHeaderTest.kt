package com.piyushdoorwar.ahaarly.ui.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class TabHeaderTest {
    private fun source(path: String): String {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/$path"
        return listOf(File(relative), File("app", relative)).first { it.isFile }.readText()
    }

    @Test fun `NV-16 a tab screen header has a 48dp slot on each side and a centred title`() {
        val page = source("settings/SettingsScreen.kt").substringAfter("internal fun SettingsPage(")
        val tab = page.substringAfter("if (onBack == null) {").substringBefore("} else Row(")
        assertTrue(tab.contains("Spacer(Modifier.size(48.dp))"))
        assertTrue(tab.contains("textAlign = TextAlign.Center"))
        assertTrue(tab.contains("widthIn(min = 48.dp).heightIn(min = 48.dp)"))
        assertTrue(tab.contains("MaterialTheme.typography.titleLarge"))
    }

    @Test fun `NV-16 Chat keeps the same title style and 8dp vertical padding`() {
        val chat = source("day/DayMessageComponents.kt").substringAfter("internal fun ChatHeader(")
        assertTrue(chat.contains("Text(\"Ahaarly\", style = MaterialTheme.typography.titleLarge)"))
        assertTrue(chat.contains("vertical = AhaarlySpacing.s"))
    }
}
