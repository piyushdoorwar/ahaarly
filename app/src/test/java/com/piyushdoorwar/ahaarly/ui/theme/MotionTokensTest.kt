package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MotionTokensTest {
    @Test fun `LK-62 composables read durations and easing only from AhaarlyMotion`() {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui"
        val root = listOf(File(relative), File("app", relative)).first { it.isDirectory }
        val raw = Regex("""\btween\(|\bspring\(|CubicBezierEasing\(|\bLinearEasing\b|FastOutSlowInEasing|LinearOutSlowInEasing|""" +
            """durationMillis\s*=\s*[0-9]|delayMillis\s*=\s*[0-9]|appMotionDuration\(\s*[0-9]""")
        val violations = root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.parentFile.name != "theme" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (!line.trimStart().startsWith("import ") && raw.containsMatchIn(line)) "${file.name}:${index + 1}: ${line.trim()}" else null
                }
            }.toList()
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test fun `LK-62 the scale and curves match Material 3 and the spec`() {
        assertEquals(150, AhaarlyMotion.SMALL)
        assertTrue(AhaarlyMotion.CARD in 250..300 && AhaarlyMotion.SHEET in 250..300)
        assertTrue(AhaarlyMotion.PAGE <= 400 && AhaarlyMotion.TRANSFORM <= 400)
        assertEquals(600, AhaarlyMotion.CREDITS)
        assertEquals(CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f), AhaarlyMotion.EmphasizedDecelerate)
        assertEquals(CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f), AhaarlyMotion.EmphasizedAccelerate)
        assertEquals(CubicBezierEasing(0.2f, 0f, 0f, 1f), AhaarlyMotion.Standard)
        // The preview mirrors the same tokens.
        val css = listOf(File("../ui-preview/design.css"), File("ui-preview/design.css")).first { it.isFile }.readText()
        listOf("--motion-small: 150ms", "--motion-card: 250ms", "--motion-sheet: 300ms", "--motion-page: 400ms",
            "--motion-credits: 600ms", "--ease-enter: cubic-bezier(0.05, 0.7, 0.1, 1)",
            "--ease-exit: cubic-bezier(0.3, 0, 0.8, 0.15)", "--ease-standard: cubic-bezier(0.2, 0, 0, 1)")
            .forEach { assertTrue("preview defines $it", it in css) }
    }
}
