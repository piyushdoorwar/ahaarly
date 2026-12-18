package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.format.Numbers

/**
 * MP-73: a food chosen from My Foods or entered by hand reads in the chat as a typed meal.
 * The user text is the amount, unit and name; the reply is local text with no AI.
 */
object ChosenFood {
    const val SAVED_REPLY = "From My Foods. Review before saving."
    const val MANUAL_REPLY = "Entered by you. Review before saving."

    fun text(quantity: Double, unit: String, name: String): String =
        listOf(Numbers.forClaude(quantity, unit), unit.trim(), name.trim()).filter { it.isNotBlank() }
            .joinToString(" ").take(200)

    fun reply(source: String): String = if (source == "my_food") SAVED_REPLY else MANUAL_REPLY
}
