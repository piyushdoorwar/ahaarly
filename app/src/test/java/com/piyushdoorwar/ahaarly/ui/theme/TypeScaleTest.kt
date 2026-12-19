package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TypeScaleTest {
    private val styles: Map<String, TextStyle> = with(AhaarlyTypography) {
        mapOf(
            "displayLarge" to displayLarge, "displayMedium" to displayMedium, "displaySmall" to displaySmall,
            "headlineLarge" to headlineLarge, "headlineMedium" to headlineMedium, "headlineSmall" to headlineSmall,
            "titleLarge" to titleLarge, "titleMedium" to titleMedium, "titleSmall" to titleSmall,
            "bodyLarge" to bodyLarge, "bodyMedium" to bodyMedium, "bodySmall" to bodySmall,
            "labelLarge" to labelLarge, "labelMedium" to labelMedium, "labelSmall" to labelSmall,
        )
    }

    @Test fun `LK-55 every type style is on the seven-size scale with its line height`() {
        styles.forEach { (name, style) ->
            val size = style.fontSize.value.toInt()
            val line = AhaarlyTypeScale.lineHeights[size]
            assertTrue("$name uses ${style.fontSize}", line != null && style.fontSize.value == size.toFloat())
            assertEquals("$name line height", line!!.toFloat(), style.lineHeight.value)
            assertTrue("$name weight", style.fontWeight in setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold))
        }
        assertEquals(18f, AhaarlyTypography.titleMedium.fontSize.value)
        assertEquals(24f, AhaarlyTypography.titleLarge.fontSize.value)
        assertEquals(32f, AhaarlyTypography.headlineMedium.fontSize.value)
        assertEquals(40f, AhaarlyTypography.headlineMedium.lineHeight.value)
    }

    @Test fun `LK-55 no composable outside ui theme sets a fontSize literal`() {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui"
        val root = listOf(File(relative), File("app", relative)).first { it.isDirectory }
        val literal = Regex("""fontSize\s*=\s*[0-9]""")
        val spLiteral = Regex("""\b[0-9]+(\.[0-9]+)?\.sp\b""")
        val violations = root.walkTopDown().filter { it.isFile && it.extension == "kt" && "theme" !in it.parentFile.name }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (literal.containsMatchIn(line) || spLiteral.containsMatchIn(line)) "${file.name}:${index + 1}: $line" else null
                }
            }.toList()
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }
}
