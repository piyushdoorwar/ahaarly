package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CornerRadiiTest {
    @Test fun `LK-57 shapes in ui theme are only the five radii`() {
        assertEquals(listOf(6.dp, 12.dp, 16.dp, 24.dp), AhaarlyRadii.values)
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui"
        val root = listOf(File(relative), File("app", relative)).first { it.isDirectory }
        val literal = Regex("""(?:RoundedCornerShape|CornerRadius)\(\s*([0-9]+(?:\.[0-9]+)?)\.dp""")
        val allowed = setOf(6.0, 12.0, 16.0, 24.0)
        val violations = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
            literal.findAll(file.readText()).filter { it.groupValues[1].toDouble() !in allowed }
                .map { "${file.name}: ${it.value}" }
        }.toList()
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }
}
