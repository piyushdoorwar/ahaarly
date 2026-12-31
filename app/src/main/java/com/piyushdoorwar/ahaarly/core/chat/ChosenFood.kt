package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.format.Numbers

/**
 * MP-73: a food chosen from My Foods or entered by hand reads in the chat as a typed meal.
 * The user text is the amount, unit and name, or the name alone for Select food; the reply is local text with no AI, drawn as one
 * quiet done-line like "Checked your saved foods" (LK-10). The proposal card below it is the review.
 */
object ChosenFood {
    const val SAVED_REPLY = "From My Foods"
    const val MANUAL_REPLY = "Entered by you"
    /** MP-65: Add to today's log from the meal plan. */
    const val PLAN_REPLY = "From your meal plan"
    /** A label turn (28); the same text the label reading already stores. */
    const val LABEL_REPLY = "Read from label"

    /** Replies stored before 2026-12-19 keep their old sentence; they draw as the new line (display only). */
    private val legacy = mapOf(
        "From My Foods. Review before saving." to SAVED_REPLY,
        "Entered by you. Review before saving." to MANUAL_REPLY,
        "From your meal plan. Review before saving." to PLAN_REPLY,
        "Read from label. Review before saving." to LABEL_REPLY,
    )
    private val lines = setOf(SAVED_REPLY, MANUAL_REPLY, PLAN_REPLY, LABEL_REPLY)

    /** Stored texts of a chosen-food or meal-plan reply, old and new (not the label reply). */
    val proposalReplies: Set<String> = setOf(SAVED_REPLY, MANUAL_REPLY, PLAN_REPLY) +
        legacy.filterValues { it != LABEL_REPLY }.keys

    fun text(quantity: Double, unit: String, name: String): String =
        listOf(Numbers.forClaude(quantity, unit), unit.trim(), name.trim()).filter { it.isNotBlank() }
            .joinToString(" ").take(200)

    /** MP-73: Select food says the name only, because the amount can change on its card (CF-22). */
    fun message(source: String, quantity: Double, unit: String, name: String): String =
        if (source == "my_food") name.trim().take(200) else text(quantity, unit, name)

    fun reply(source: String): String = if (source == "my_food") SAVED_REPLY else MANUAL_REPLY

    /** The done-line a stored local reply draws as, or null when the text is not one of the four. */
    fun doneLine(text: String?): String? = text?.let { legacy[it] ?: it.takeIf(lines::contains) }
}
