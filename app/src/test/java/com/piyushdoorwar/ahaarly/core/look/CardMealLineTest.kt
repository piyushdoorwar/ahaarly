package com.piyushdoorwar.ahaarly.core.look

import com.piyushdoorwar.ahaarly.core.model.MealType.DINNER
import com.piyushdoorwar.ahaarly.core.model.MealType.LUNCH
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardMealLineTest {
    @Test fun `LK-113 an item does not repeat the one meal the card names`() {
        assertFalse(CardMealLine.shows(LUNCH, listOf(LUNCH, LUNCH), controlShown = true))
    }

    @Test fun `LK-113 with several meals each item shows its own`() {
        assertTrue(CardMealLine.shows(LUNCH, listOf(LUNCH, DINNER), controlShown = true))
        assertTrue(CardMealLine.shows(DINNER, listOf(LUNCH, DINNER), controlShown = true))
    }

    @Test fun `LK-113 an item keeps a meal the card does not name`() {
        // An edited entry from another meal, or a card with no meal control.
        assertTrue(CardMealLine.shows(DINNER, listOf(LUNCH), controlShown = true))
        assertTrue(CardMealLine.shows(LUNCH, listOf(LUNCH), controlShown = false))
    }
}
