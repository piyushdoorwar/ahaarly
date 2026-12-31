package com.piyushdoorwar.ahaarly.cost

import com.piyushdoorwar.ahaarly.core.chat.AskedChoice
import com.piyushdoorwar.ahaarly.core.format.Numbers
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** MR-11, `--reply`: the operator's screen and keyboard. What passes here is never logged or written. */
internal interface Terminal : AutoCloseable {
    fun show(text: String)
    /** The next typed line, or null when there is no more input. Waits as long as it takes. */
    fun line(): String?
    /** Ctrl-C. */
    val stopped: Boolean
    override fun close() {}
}

/**
 * The two named pipes that scripts/photo_model_test.sh keeps in a private folder: Gradle does not pass a
 * terminal to the test, and it keeps whatever the test prints. Ctrl-C leaves an empty file named `stop`.
 */
internal class PipeTerminal(private val folder: File) : Terminal {
    private val screen = FileOutputStream(File(folder, "screen"))
    private val keys = FileInputStream(File(folder, "keys"))
    override fun show(text: String) { screen.write("$text\n".encodeToByteArray()); screen.flush() }
    override fun line(): String? {
        // Typed before the question was on the screen.
        while (keys.available() > 0) keys.read()
        if (stopped) return null
        val bytes = java.io.ByteArrayOutputStream()
        while (true) when (val next = keys.read()) {
            -1 -> return null
            '\n'.code -> return bytes.toByteArray().decodeToString()
            else -> bytes.write(next)
        }
    }
    override val stopped: Boolean get() = File(folder, "stop").exists()
    override fun close() { screen.close(); keys.close() }
}

/** What the operator sends next. [choice] holds the picked values of a choice card. */
internal data class OperatorReply(val text: String, val choice: List<String>?, val asListed: Boolean)

/** The words on the operator's screen and what a typed line means. */
internal class PhotoTalk(private val terminal: Terminal) {
    val stopped: Boolean get() = terminal.stopped

    fun photo(number: Int, of: Int, file: File, who: String) = terminal.show("\nphoto $number of $of ($who): ${clean(file.absolutePath)}")

    /** Null when the operator stops. */
    fun reply(said: String?, asked: AskedChoice?): OperatorReply? {
        said?.let { terminal.show("Claude: ${clean(it)}") }
        val question = asked?.question
        if (question != null) {
            terminal.show("Claude: ${clean(question.question)}")
            question.options.forEachIndexed { i, option -> terminal.show("  ${i + 1}  ${clean(option.label)}") }
        }
        val numbers = if (question == null) "" else if (question.multi) "numbers such as 1 2, " else "a number, "
        terminal.show("Your reply (${numbers}words, Enter for \"$ENTER\", or stop):")
        val typed = line() ?: return null
        if (typed.isEmpty()) return OperatorReply(ENTER, null, true)
        val picked = typed.split(Regex("[\\s,]+")).filter(String::isNotEmpty).map { it.toIntOrNull() }
        if (question != null && picked.isNotEmpty() && picked.all { it in 1..question.options.size } && (question.multi || picked.size == 1)) {
            val options = picked.distinct().map { question.options[it!! - 1] }
            return OperatorReply(options.joinToString(", ") { it.label }, options.map { it.value }, false)
        }
        return OperatorReply(typed, null, typed == ENTER)
    }

    fun card(foods: List<ProposedFood>, drinks: List<String>) {
        terminal.show("Card:")
        foods.forEach { food ->
            terminal.show("  ${clean(food.name)}, ${clean(food.portion)}: ${values(food.amounts)}")
        }
        drinks.forEach { terminal.show("  ${clean(it)} (drink)") }
        if (foods.size > 1) terminal.show("  Total: " + values(SHOWN.associate { (key, _, _) -> key to foods.sumOf { it.amounts[key] ?: 0.0 } }))
    }

    /** Right or wrong; null when the operator stops. */
    fun mark(): String? {
        while (true) {
            terminal.show("Is it right? (r = right, w = wrong, or stop):")
            when (line()?.lowercase() ?: return null) {
                "r", PhotoScore.RIGHT -> return PhotoScore.RIGHT
                "w", PhotoScore.WRONG -> return PhotoScore.WRONG
            }
        }
    }

    fun note(text: String) = terminal.show(text)

    private fun line(): String? = terminal.line()?.let(::clean)?.trim()?.takeUnless { it.equals("stop", ignoreCase = true) }

    private fun values(amounts: Map<String, Double>) = SHOWN.joinToString(", ") { (key, name, unit) ->
        listOf(name, Numbers.text(amounts[key] ?: 0.0, unit), unit).filter(String::isNotEmpty).joinToString(" ")
    }

    companion object {
        const val MOST = 3
        const val ENTER = "I ate all of it."
        private val SHOWN = listOf(Triple("kcal", "", "kcal"), Triple("protein_g", "protein", "g"),
            Triple("carbs_g", "carbs", "g"), Triple("fat_g", "fat", "g"))

        /** No control characters except a new line, and none that reverse the text. */
        fun clean(text: String) = text.replace('\t', ' ')
            .replace(Regex("[\\p{Cc}&&[^\\n]]|[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]"), "")
    }
}
