package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** SK-04, SK-05: how a rejected call is answered and how many corrections a message gets. */
object SkillLimits {
    const val MAX_CORRECTIONS = 2

    /** The `is_error` tool result content: the reasons, and on the last one, the instruction to ask. */
    fun errorResult(errors: List<String>, stop: Boolean): String = buildJsonObject {
        put("status", "rejected")
        put("errors", JsonArray(errors.map(::JsonPrimitive)))
        put(
            "next",
            if (stop) {
                "Do not call this tool again for this message. Ask the user one short question in your own words " +
                    "about what is missing; use ask_choice when the answer is one of a few known options."
            } else {
                "Nothing was shown or saved. Fix the named fields and call the tool again, or ask the user " +
                    "if the missing detail is theirs to give."
            },
        )
    }.toString()
}
