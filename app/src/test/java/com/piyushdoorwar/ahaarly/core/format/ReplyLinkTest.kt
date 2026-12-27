package com.piyushdoorwar.ahaarly.core.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplyLinkTest {
    @Test fun `SEC-14 an https link with a host keeps its address`() {
        assertEquals(ReplyLink("example.com", "https://example.com/a?b=1#c"), ReplyLink.read("https://example.com/a?b=1#c"))
        assertEquals(ReplyLink("example.com", "https://example.com"), ReplyLink.read("https://Example.COM"))
        assertEquals(ReplyLink("example.com", "https://example.com:8443/x"), ReplyLink.read("https://example.com:8443/x"))
        assertEquals("example.com", ReplyLink.read("https://example.com/@someone")?.host)
        assertEquals("[2001:db8::1]", ReplyLink.read("https://[2001:db8::1]/x")?.host)
    }

    @Test fun `SEC-14 http, javascript, intent, data and hostless links are plain text`() {
        listOf(
            "http://example.com", "javascript:alert(1)", "intent://example.com#Intent;end", "data:text/html,hi",
            "file:///sdcard/x", "content://media/1", "https://", "https:///path", "https://:443", "https:example.com",
            "//example.com", "example.com", "", "https://?q=example.com", "https://[x]/", "https://[",
        ).forEach { assertNull(it, ReplyLink.read(it)) }
    }

    @Test fun `SEC-14 an address with a user name or password is plain text`() {
        listOf(
            "https://bank.example@evil.example/", "https://user:secret@evil.example", "https://@evil.example",
            "https://bank.example%40evil.example/", "https://a:b@[2001:db8::1]/",
        ).forEach { assertNull(it, ReplyLink.read(it)) }
    }

    @Test fun `SEC-14 a look-alike host is named in its xn form and that is what opens`() {
        // The first letter is a Cyrillic a (U+0430), which reads as "apple".
        val link = ReplyLink.read("https://\u0430pple.example/pay")
        assertEquals("xn--pple-43d.example", link?.host)
        assertEquals("https://xn--pple-43d.example/pay", link?.url)
        assertEquals("example.com", ReplyLink.read("https://example\u3002com/")?.host)
    }

    @Test fun `SEC-14 characters that disguise an address are refused`() {
        listOf(
            "https://good.example\\@evil.example/", "https://good.example\\.evil.example", "https://good.example /x",
            "https://good\u200B.example/", "https://good.example/\u202Egpj.exe", "https://good.example/\n",
            "https://good.example:80:90/", "https://good.example:port/", "https://good.example;evil.example/",
        ).forEach { assertNull(it, ReplyLink.read(it)) }
    }
}
