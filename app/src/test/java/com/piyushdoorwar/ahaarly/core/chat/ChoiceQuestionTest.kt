package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class ChoiceQuestionTest {
    private fun input(options: String, question: String = "Which oat bowl?") =
        """{"question":"$question","multi":false,"options":[$options]}"""

    private fun rejected(input: String): String? = try {
        ChoiceQuestion.parse(input)
        fail("expected a rejection")
        null
    } catch (e: IllegalArgumentException) {
        e.message
    }

    @Test
    fun `SK-42 accepts two to six options with unique labels and values`() {
        val parsed = ChoiceQuestion.parse(input("""{"label":"Invented oats 500 g","value":"ref1"},{"label":"Invented oats 1 kg","value":"ref2"}"""))
        assertEquals(2, parsed.options.size)
        assertEquals("ref2", parsed.options[1].value)
    }

    @Test
    fun `SK-42 rejects too few options, duplicates and a blank question`() {
        assertEquals("ask_choice.options: give 2 to 6 options", rejected(input("""{"label":"One","value":"a"}""")))
        assertEquals("ask_choice.options: labels must be unique",
            rejected(input("""{"label":"Same","value":"a"},{"label":"same","value":"b"}""")))
        assertEquals("ask_choice.options: values must be unique",
            rejected(input("""{"label":"A","value":"x"},{"label":"B","value":"x"}""")))
        assertEquals("ask_choice.question: missing", rejected(input("""{"label":"A","value":"a"},{"label":"B","value":"b"}""", " ")))
    }

    @Test
    fun `SK-44 answers carry the selection or mark a typed reply`() {
        assertEquals(listOf("ref1"), ChoiceQuestion.selected(ChoiceQuestion.answer(listOf("ref1"))))
        assertNull(ChoiceQuestion.selected(ChoiceQuestion.answer(null)))
        assertEquals("""{"selected":[],"answered_in_text":true}""", ChoiceQuestion.answer(null))
    }
}
