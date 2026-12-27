package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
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

    @Test fun `SEC-14 an image named in a reply is only its description`() {
        // The chat draws text nodes only: there is no image node to load, here or in the copied text.
        val source = "Look: ![Invented soup photo](https://planted.example/pixel.png?data=1)"
        val text = readableMarkdown(source)
        assertTrue(text.contains("Invented soup photo"))
        assertEquals("Look: Invented soup photo", chatInlineText(source))
    }

    @Test fun `SEC-14 only an https address without a user name can be tapped`() {
        assertEquals(listOf("https://example.com/a"), chatLinkTargets("[a](https://example.com/a)"))
        assertEquals(listOf("https://xn--pple-43d.example/"), chatLinkTargets("[b](https://\u0430pple.example/)"))
        listOf("http://example.com", "javascript:alert(1)", "intent://x#Intent;end", "data:text/html,hi",
            "https://bank.example@evil.example/").forEach {
            assertEquals(it, emptyList<String>(), chatLinkTargets("[tap]($it)"))
            assertEquals(it, "tap", chatInlineText("[tap]($it)"))
        }
    }
}
