package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ChosenFoodTest {
    @Test fun `MP-73 the chat turn reads as the amount unit and name`() {
        assertEquals("1 bowl Homemade dal", ChosenFood.text(1.0, "bowl", "Homemade dal"))
        assertEquals("1.5 bowl Poha", ChosenFood.text(1.5, " bowl ", " Poha "))
        assertEquals("120 g Invented oats", ChosenFood.text(120.0, "g", "Invented oats"))
    }

    @Test fun `MP-73 the local reply names where the food came from`() {
        assertEquals("From My Foods. Review before saving.", ChosenFood.reply("my_food"))
        assertEquals("Entered by you. Review before saving.", ChosenFood.reply("manual"))
    }
}
