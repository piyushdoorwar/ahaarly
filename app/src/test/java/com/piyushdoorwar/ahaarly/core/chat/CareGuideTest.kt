package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.format.IndianDigits
import com.piyushdoorwar.ahaarly.core.plan.PlannerPrompt
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CareGuideTest {
    private fun text(system: kotlinx.serialization.json.JsonArray) =
        system.first().jsonObject.getValue("text").jsonPrimitive.content
    private val chat = text(RequestPlan.system())
    private val editor = text(RequestPlan.foodEditorSystem())

    @Test fun `CL-22 CL-23 every chat carries the health and language rules`() {
        listOf(chat, editor, PlannerPrompt.system).forEach {
            assertTrue("Call 112 or your local emergency number now." in it)
            assertTrue("14416" in it)
            assertTrue("under 1,200 kcal a day (1,500 for a man)" in it)
            assertTrue("religious or cultural fast is not distress" in it)
            assertTrue("under 18" in it)
            assertTrue("language and script of the user's last message" in it)
        }
    }

    @Test fun `CL-24 CL-25 the food chat carries the photo and short answer rules`() {
        assertTrue("log nothing from the list alone" in chat)
        assertTrue("Never describe a person in a photo" in chat)
        assertTrue("at most about 120 words" in chat)
        // MF-15a: a My Foods reply names each changed nutrient, so the length rule is not sent there.
        assertFalse("at most about 120 words" in editor)
    }

    @Test fun `DH-35a the app writes the not-counted note, not Claude`() {
        assertFalse("Hydration was not counted" in chat)
        assertFalse("write the one sentence" in chat)
        assertTrue("The app tells the user that it was not counted" in chat)
    }

    @Test fun `CL-23 a plain entry reads digits of Indian scripts`() {
        listOf("२५० ml water", "২৫০ ml water", "੨੫੦ ml water", "૨૫૦ ml water", "୨୫୦ ml water", "௨௫௦ ml water",
            "౨౫౦ ml water", "೨೫೦ ml water", "൨൫൦ ml water", "۲۵۰ ml water", "250 ml water").forEach {
            assertEquals(it, QuickRead(listOf(QuickItem.Water(250.0)), true), QuickEntry.read(it, emptyList(), 250.0, null))
        }
        assertEquals("0.5 रोटी", IndianDigits.toLatin("०.५ रोटी"))
        assertEquals("½ glass", IndianDigits.toLatin("½ glass"))
    }
}
