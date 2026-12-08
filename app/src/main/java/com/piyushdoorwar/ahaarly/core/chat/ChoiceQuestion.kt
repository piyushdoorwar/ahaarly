package com.piyushdoorwar.ahaarly.core.chat

import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** SK-40..SK-46: a question Claude asks with tappable options. */
@Serializable
data class ChoiceQuestion(val question: String, val multi: Boolean, val options: List<ChoiceOption>) {
    companion object {
        const val TOOL = "ask_choice"
        private val json = Json { ignoreUnknownKeys = true }

        /** SK-42: rejects a malformed question with a reason Claude can act on. */
        fun parse(input: String): ChoiceQuestion {
            val raw = json.decodeFromString<ChoiceQuestion>(input)
            val question = raw.question.trim()
            require(question.isNotEmpty()) { "ask_choice.question: missing" }
            require(question.length <= 120) { "ask_choice.question: at most 120 characters" }
            require(raw.options.size in 2..6) { "ask_choice.options: give 2 to 6 options" }
            val options = raw.options.mapIndexed { index, option ->
                val label = option.label.trim()
                val value = option.value.trim()
                require(label.isNotEmpty() && label.length <= 60) { "ask_choice.options[$index].label: 1 to 60 characters" }
                require(value.isNotEmpty()) { "ask_choice.options[$index].value: missing" }
                ChoiceOption(label, value)
            }
            require(options.map { it.label.lowercase(Locale.ROOT) }.toSet().size == options.size) {
                "ask_choice.options: labels must be unique"
            }
            require(options.map { it.value }.toSet().size == options.size) { "ask_choice.options: values must be unique" }
            return ChoiceQuestion(question, raw.multi, options)
        }

        /** SK-44: the tool result for an answer; typed replies carry no selection. */
        fun answer(selected: List<String>?): String = buildJsonObject {
            put("selected", JsonArray(selected.orEmpty().map(::JsonPrimitive)))
            if (selected == null) put("answered_in_text", true)
        }.toString()

        /** SK-45: the values chosen in a stored answer, or null when it was typed. */
        fun selected(result: String): List<String>? = runCatching {
            val answer = json.decodeFromString<Answer>(result)
            if (answer.answered_in_text) null else answer.selected
        }.getOrNull()
    }

    @Serializable
    private data class Answer(val selected: List<String> = emptyList(), val answered_in_text: Boolean = false)
}

@Serializable
data class ChoiceOption(val label: String, val value: String)
