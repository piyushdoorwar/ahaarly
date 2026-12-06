package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownTest {
    @Test fun `copy keeps formatted message content readable`() {
        val text = readableMarkdown(
            """
            ## Lunch

            - **Invented soup**

            | Item | Energy |
            | --- | --- |
            | Soup | 95 kcal |
            """.trimIndent(),
        )
        assertTrue(text.contains("Invented soup"))
        assertTrue(text.contains("95 kcal"))
        assertFalse(text.contains("**"))
    }
}
