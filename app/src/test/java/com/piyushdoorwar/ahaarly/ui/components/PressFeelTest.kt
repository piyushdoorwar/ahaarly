package com.piyushdoorwar.ahaarly.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PressFeelTest {
    @Test fun `LK-64 a held control scales to 0_97 and nothing moves without motion`() {
        assertEquals(0.97f, pressedScale(pressed = true, enabled = true, motion = true))
        assertEquals(1f, pressedScale(pressed = false, enabled = true, motion = true))
        assertEquals(1f, pressedScale(pressed = true, enabled = false, motion = true))
        assertEquals(1f, pressedScale(pressed = true, enabled = true, motion = false))
    }

    @Test fun `LK-64 and LK-65 shared controls press and haptics stay platform constants`() {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/components"
        val root = listOf(File(relative), File("app", relative)).first { it.isDirectory }
        listOf("BrandControls.kt", "AppNavigationRow.kt", "ActionSheet.kt", "PageBand.kt").forEach {
            assertTrue("$it presses", "pressFeel(" in File(root, it).readText())
        }
        val ui = root.parentFile
        val custom = ui.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""VibrationEffect|Vibrator|vibrate\(""").containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), custom)
    }
}
