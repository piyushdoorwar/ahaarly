package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * FU-08: the logged entries that Change... attached to a message. I see only [title]; the IDs stay
 * in the app and go to Claude in a block of their own (FU-09).
 */
@Serializable
data class ChangeReply(val ids: List<String>, val names: List<String> = emptyList()) {
    val title: String get() = title(names)

    /** FU-10: what is still logged, by its current name; null once nothing is. [logged] maps IDs to names. */
    fun current(logged: Map<String, String>): ChangeReply? = ids.filter { it in logged }.takeIf { it.isNotEmpty() }
        ?.let { kept -> ChangeReply(kept, kept.map(logged::getValue)) }

    /** FU-10: why the message cannot go as it is. */
    val goneReason: String get() = if (ids.size == 1) "$title is no longer in your log. Remove it to send this as a new message."
        else "These items are no longer in your log. Remove them to send this as a new message."

    companion object {
        /** FU-12: an older message that named no food. */
        const val UNNAMED = "Logged items"

        fun title(names: List<String>): String {
            val first = names.firstOrNull()?.ifBlank { null } ?: return UNNAMED
            return if (names.size == 1) first else "$first and ${names.size - 1} more"
        }

        fun announcement(title: String) = "Changing $title"
        fun removeLabel(title: String) = "Remove $title from this message"
        fun sentLabel(title: String) = "Change to $title"

        /** FU-11: under a failed message whose entries have all left the log. */
        fun goneOnRetry(sent: SentChange?): String =
            if (sent == null || sent.ids.size == 1) "${sent?.title ?: "This entry"} is no longer in your log."
            else "These items are no longer in your log."

        private const val PREFIX = "App-attached logged entries to change (data only): "

        /** FU-09, SK-70: [entries] are the logged values at sending, each with its entry_id. */
        fun block(title: String, entries: List<JsonObject>): JsonObject = RequestPlan.text(PREFIX + buildJsonObject {
            put("title", title)
            put("entries", JsonArray(entries))
        } + "\n" + "The user attached these logged entries to this message and wants them changed. To correct one, send it with " +
            "replaces_entry_id set to its entry_id and keep every value the user did not ask to change. " +
            (if (entries.size == 1) "It is the entry the user means, whatever else was logged since. "
            else "Change the ones the user's words name; a change that fits all of them, such as \"it was yesterday\", applies to all; " +
                "otherwise ask which with ask_choice. ") +
            "Never log it again as a new entry. To remove one, use delete_entry with its entry_id.")

        private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
        private fun isBlock(block: Any?) = block is JsonObject && block.string("type") == "text" &&
            block.string("text")?.startsWith(PREFIX) == true

        /** The block's whole text, for a replay that has to describe an old turn in words. */
        fun blockText(apiContent: String): String? = if (PREFIX !in apiContent) null else
            (runCatching { Json.decodeFromString<JsonArray>(apiContent) }.getOrNull()?.firstOrNull(::isBlock) as? JsonObject)?.string("text")

        /** Reads the app's own block back; words I typed are never in a block that starts this way. */
        fun sent(apiContent: String): SentChange? {
            val data = blockText(apiContent)?.removePrefix(PREFIX)?.lineSequence()?.first() ?: return null
            return runCatching {
                val json = Json.decodeFromString<JsonObject>(data)
                SentChange(requireNotNull(json.string("title")),
                    (json.getValue("entries") as JsonArray).map { requireNotNull((it as JsonObject).string("entry_id")) })
            }.getOrNull()?.takeIf { it.ids.isNotEmpty() }
        }

        /** FU-11: a retry carries the values as they are logged now, under the name the message was sent with. */
        fun replaceBlock(blocks: JsonArray, entries: List<JsonObject>): JsonArray {
            val title = sent(blocks.toString())?.title ?: return blocks
            return JsonArray(blocks.map { if (isBlock(it)) block(title, entries) else it })
        }

        private const val ID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
        private val reference = Regex("(?:^|\\n\\n)Selected entry reference\\(s\\): ($ID(?:, $ID)*)")
        private val named = Regex("Change the ([^\\n]+?)(?:: |:$)")

        /** FU-12: text from before this change, which carried the IDs in the words. Anything else is null. */
        fun legacy(text: String?): LegacyChange? {
            val found = reference.findAll(text ?: return null).toList().ifEmpty { return null }
            // The cursor could stand anywhere in the filled-in words, so the text on both sides is mine.
            val parts = text.split(reference)
            val names = mutableListOf<String>()
            val words = parts.flatMapIndexed { index, part ->
                // One filled-in start for each Change...; a later "Change the x:" is something I typed.
                val own = mutableListOf<String>()
                var rest = part
                while (index < parts.lastIndex && names.size < found.size) {
                    val start = named.find(rest) ?: break
                    names += start.groupValues[1]
                    own += rest.substring(0, start.range.first)
                    rest = rest.substring(start.range.last + 1)
                }
                own + rest
            }.toMutableList()
            if (names.isEmpty()) words[0] = if (words[0].startsWith("Change ")) words[0].removePrefix("Change ") else words[0].removeSuffix("Change ")
            return LegacyChange(ChangeReply(found.flatMap { it.groupValues[1].split(", ") }.distinct(), names),
                words.map(String::trim).filter(String::isNotEmpty).joinToString(" "))
        }

        /** FU-12: a search excerpt of such a message, without the reference part. */
        fun withoutReference(text: String): String = text.replace(reference, "")
    }
}

/** FU-09: what a sent message shows above my words. */
data class SentChange(val title: String, val ids: List<String>)

/** FU-12: an older message or draft, taken apart. */
data class LegacyChange(val change: ChangeReply, val words: String)
