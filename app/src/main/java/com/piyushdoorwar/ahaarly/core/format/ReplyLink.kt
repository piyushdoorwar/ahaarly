package com.piyushdoorwar.ahaarly.core.format

import java.net.IDN
import java.util.Locale

/** SEC-14: a link from a reply that may be offered; [url] opens the same [host] the question names. */
internal data class ReplyLink(val host: String, val url: String) {
    companion object {
        private const val SCHEME = "https://"
        private val asciiHost = Regex("[a-z0-9_](?:[a-z0-9._-]*[a-z0-9_])?\\.?|\\[[0-9a-f:.]+]")
        private val port = Regex("(?::[0-9]{1,5})?")

        /**
         * SEC-14: null means the link stays plain text: not `https://`, no host, a user name or
         * password before the host, or a character that could make the address read as another one.
         * A host in other letters comes back in its `xn--` form.
         */
        fun read(destination: String): ReplyLink? {
            if (!destination.startsWith(SCHEME)) return null
            if (destination.any(::misleading)) return null
            val rest = destination.removePrefix(SCHEME)
            val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
            val authority = rest.take(end)
            if ('@' in authority || '%' in authority) return null
            val split = if (authority.startsWith("[")) authority.indexOf(']') + 1
            else authority.indexOf(':').let { if (it < 0) authority.length else it }
            val typedHost = authority.take(split)
            val portText = authority.drop(split)
            if (typedHost.isEmpty() || !port.matches(portText)) return null
            val host = runCatching {
                if (typedHost.startsWith("[")) typedHost else IDN.toASCII(typedHost)
            }.getOrNull()?.lowercase(Locale.ROOT) ?: return null
            if (!asciiHost.matches(host)) return null
            return ReplyLink(host, SCHEME + host + portText + rest.drop(end))
        }

        /** Spaces, controls, a backslash (browsers read it as `/`) and invisible or direction marks. */
        private fun misleading(c: Char): Boolean = c == '\\' || c.isWhitespace() || c.isISOControl() ||
            Character.getType(c) == Character.FORMAT.toInt()
    }
}
