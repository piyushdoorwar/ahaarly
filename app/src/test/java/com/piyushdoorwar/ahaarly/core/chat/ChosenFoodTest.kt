package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChosenFoodTest {
    @Test fun `MP-73 the chat turn reads as the amount unit and name`() {
        assertEquals("1 bowl Homemade dal", ChosenFood.text(1.0, "bowl", "Homemade dal"))
        assertEquals("1.5 bowl Poha", ChosenFood.text(1.5, " bowl ", " Poha "))
        assertEquals("120 g Invented oats", ChosenFood.text(120.0, "g", "Invented oats"))
    }

    @Test fun `MP-73 CF-22 a Select food turn says the name only`() {
        assertEquals("Homemade dal", ChosenFood.message("my_food", 1.0, "bowl", " Homemade dal "))
        assertEquals("1 bowl Homemade dal", ChosenFood.message("manual", 1.0, "bowl", "Homemade dal"))
    }

    @Test fun `MP-73 the local reply names where the food came from`() {
        assertEquals("From My Foods", ChosenFood.reply("my_food"))
        assertEquals("Entered by you", ChosenFood.reply("manual"))
    }

    @Test fun `MP-73 LK-10 the four local replies draw as one quiet done-line`() {
        assertEquals("From My Foods", ChosenFood.doneLine("From My Foods"))
        assertEquals("Entered by you", ChosenFood.doneLine("Entered by you"))
        assertEquals("From your meal plan", ChosenFood.doneLine("From your meal plan"))
        assertEquals("Read from label", ChosenFood.doneLine("Read from label"))
        assertNull(ChosenFood.doneLine("Read without AI"))
        assertNull(ChosenFood.doneLine(null))
    }

    @Test fun `MP-73 an old stored reply draws the new line`() {
        assertEquals("From My Foods", ChosenFood.doneLine("From My Foods. Review before saving."))
        assertEquals("Entered by you", ChosenFood.doneLine("Entered by you. Review before saving."))
        assertEquals("From your meal plan", ChosenFood.doneLine("From your meal plan. Review before saving."))
        assertEquals("Read from label", ChosenFood.doneLine("Read from label. Review before saving."))
        assertTrue("From My Foods. Review before saving." in ChosenFood.proposalReplies)
    }
}
