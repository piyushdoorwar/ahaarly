package com.piyushdoorwar.ahaarly.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FloatingShadowTest {
    @Test fun `LK-58 only floating elements use the one shared shadow`() {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui"
        val root = listOf(File(relative), File("app", relative)).first { it.isDirectory }
        val raw = Regex("""\.shadow\(|shadowElevation\s*=(?!\s*0\.dp)""")
        val violations = root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "Elevation.kt" }
            .flatMap { file -> raw.findAll(file.readText()).map { "${file.name}: ${it.value}" } }.toList()
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
        val users = root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "Elevation.kt" }
            .filter { "floatingShadow(" in it.readText() }.map { it.name }.toSet()
        assertEquals(setOf("DayMessageComponents.kt", "MessageBar.kt"), users)
        assertEquals(.16f, AhaarlyElevation.LIGHT_ALPHA)
        assertEquals(.32f, AhaarlyElevation.DARK_ALPHA)
    }
}
