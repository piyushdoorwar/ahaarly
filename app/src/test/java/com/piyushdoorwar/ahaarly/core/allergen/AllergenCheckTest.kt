package com.piyushdoorwar.ahaarly.core.allergen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllergenCheckTest {
    private fun pack(allergy: String, vararg ingredients: String, name: String = "Test pack", other: String = "") =
        AllergenCheck.check(setOf(allergy), other, AllergenFood(name, ingredients = ingredients.toList(), packaged = true))
    private fun dish(allergy: String, name: String) = AllergenCheck.check(setOf(allergy), "", AllergenFood(name))
    private fun AllergenReport.text() = lines.map { it.text }
    private fun contains(a: String, w: String) = "Contains $a, one of your allergies (ingredients: $w)"
    private fun may(w: String, a: String) = "The pack says it may contain $w. $a is one of your allergies."
    private val none = listOf(AllergenCheck.NONE_FOUND)

    @Test fun `AW-22 V1 to V9`() {
        assertEquals(listOf(contains("milk", "whey")), pack("milk", "Sugar, whey powder, salt").text())
        assertEquals(none, pack("milk", "Rice, coconut milk, salt").text())
        assertEquals(none, pack("milk", "Peanut butter, cocoa butter").text())
        assertEquals(listOf(contains("peanuts", "Peanut")), pack("peanuts", "Peanut butter, salt").text())
        assertEquals(listOf(may("milk", "Milk")), pack("milk", "Ingredients: cocoa. May contain milk.").text())
        assertEquals(none, pack("milk", "Free from milk, egg and soy.", "oats, salt").text())
        assertEquals(listOf(contains("egg", "egg white")), pack("egg", "No added egg. Ingredients: wheat flour, egg white").text())
        assertEquals(none, pack("gluten", "Rice atta, ragi atta").text())
        assertEquals(listOf(contains("wheat or gluten", "Maida")), pack("gluten", "Maida, sugar").text())
    }

    @Test fun `AW-22 V10 to V16`() {
        assertEquals(listOf("Contains nuts. Tree nuts is one of your allergies; check which nut."),
            pack("tree_nuts", "sugar, cocoa\nContains: Nut").text())
        assertEquals(none, pack("peanuts", "Sugar, areca nut, coconut, nutmeg").text())
        assertEquals(listOf(contains("milk", "दूध")), pack("milk", "चीनी, दूध पाउडर").text())
        assertEquals(listOf(contains("milk", "milk solids"), AllergenCheck.PARTLY_CHECKED),
            pack("milk", "Sugar, milk solids (").text())
        assertEquals(none, pack("soy", "Emulsifier (322), sugar").text())
        assertEquals(listOf(contains("sulphites", "223")), pack("sulphites", "Dough conditioner (223)").text())
        assertEquals(none, pack("sulphites", "Energy 223 kcal", name = "Energy 223 kcal").text())
    }

    @Test fun `AW-10a wheat breads get a reminder by name, never a claim`() {
        for (name in listOf("2 rotis", "Aloo paratha", "Garlic naan", "Brown bread", "रोटी", "2 rotis and rice", "Rice with chapati",
            "Dal, rice, puri", "Roti + corn salad")) {
            val report = dish("gluten", name)
            assertEquals(name, listOf(AllergenLine("Usually made with wheat. Check.", true)), report.lines)
            assertTrue(report.warns && !report.dishUnmatched)
        }
        for (name in listOf("Bajra roti", "Jowar roti", "Rice roti", "Makki ki roti", "Singhara puri", "Gluten-free bread", "gluten free naan",
            "Breadfruit curry", "Dal tadka")) assertEquals(name, AllergenReport(dishUnmatched = true), dish("gluten", name))
        // A list word already says more, another allergy gets nothing, and a pack is read by its ingredients.
        assertEquals(listOf("Looks like wheat or gluten, one of your allergies (name: Atta)"), dish("gluten", "Atta roti").text())
        assertEquals(AllergenReport(dishUnmatched = true), dish("milk", "2 rotis"))
        assertFalse(AllergenCheck.WHEAT_BREAD in pack("gluten", name = "Milk bread").text())
    }

    @Test fun `AW-22 V17 to V25`() {
        assertEquals(listOf("Looks like milk, one of your allergies (name: Paneer)"), dish("milk", "Paneer tikka").text())
        assertEquals(AllergenReport(dishUnmatched = true), dish("milk", "Dal tadka"))
        assertEquals(listOf(AllergenCheck.WHEAT_BREAD), dish("gluten", "2 rotis").text())
        assertEquals(listOf("Looks like milk, one of your allergies (name: Milk)", AllergenCheck.PARTLY_CHECKED),
            pack("milk", name = "Toned Milk").text())
        assertEquals(listOf(contains("kiwi", "kiwi")), pack("other", "kiwi pulp", other = "kiwi, ajinomoto").text())
        assertEquals(listOf(AllergenCheck.OTHER_NOT_CHECKED), pack("other", "sugar").text())
        assertEquals(none, pack("fish", "Fishless seasoning, salt").text())
        assertEquals(listOf(may("milk", "Milk")), pack("milk", "Not suitable for people with milk allergy").text().take(1))
        assertEquals(AllergenReport(), AllergenCheck.check(emptySet(), "", AllergenFood("Milk", ingredients = listOf("milk"))))
    }

    @Test fun `AW-03 only the strongest evidence shows`() {
        assertEquals(listOf(contains("milk", "whey")),
            pack("milk", "whey. May contain milk.", name = "Milk biscuit").text())
    }

    @Test fun `AW-06 a statement alone is not a checked list`() {
        assertEquals(listOf(AllergenCheck.NOT_CHECKED), pack("fish", "Contains: milk").text())
        assertEquals(listOf("Contains milk, one of your allergies (the pack says Contains: Milk)", AllergenCheck.PARTLY_CHECKED),
            pack("milk", "Contains: Milk").text())
    }

    @Test fun `AW-06 a translated or Vietnamese list warns but never counts as checked`() {
        val thai = "Translated from Thai:\nRice flour, coconut, milk powder, salt"
        assertEquals(listOf(contains("milk", "milk"), AllergenCheck.PARTLY_CHECKED), pack("milk", thai).text())
        assertEquals(listOf(AllergenCheck.NOT_CHECKED), pack("fish", thai).text())
        assertEquals(listOf(AllergenCheck.NOT_CHECKED), pack("fish", thai, "Rice flour, coconut, salt").text())
        assertEquals(listOf(AllergenCheck.NOT_CHECKED), pack("fish", "Rice flour, salt\n$thai").text())
        assertEquals(listOf(AllergenCheck.NOT_CHECKED), pack("fish", "Bột mì, đường, dầu thực vật, muối, nước mắm").text())
        assertEquals(none, pack("fish", "Wheat flour, crème fraîche, jalapeño, salt").text())
    }

    @Test fun `AW-07 plurals, accents and Devanagari marks`() {
        assertTrue(pack("tree_nuts", "Almonds, sugar").warns)
        assertTrue(pack("egg", "Méringue").warns)
        assertEquals(none, pack("fish", "Product codes 12").text())
        assertEquals(none, pack("sesame", "ताल चीनी").text())
    }

    @Test fun `AW-09 negations hide only what they cover`() {
        assertEquals(none, pack("egg", "Flour. Made without egg or milk.").text())
        assertTrue(pack("milk", "Sugar free milk chocolate").warns)
        assertEquals(none, pack("milk", "oats, dairy-free spread").text())
        assertTrue(pack("milk", "Contains no milk. Ingredients: whey").warns)
    }

    @Test fun `AW-10 an ignored phrase does not reach across a comma`() {
        assertTrue(pack("milk", "coconut, milk solids").warns)
    }

    @Test fun `AW-14 more than three words are counted and no wording says safe or free`() {
        assertEquals(listOf(contains("milk", "whey, ghee, curd and 1 more")), pack("milk", "whey, ghee, curd, paneer").text())
        val all = listOf(AllergenCheck.DISH_NOTE, AllergenCheck.NONE_FOUND, AllergenCheck.NOT_CHECKED,
            AllergenCheck.PARTLY_CHECKED, AllergenCheck.OTHER_NOT_CHECKED, AllergenCheck.PREFERENCES_TEXT,
            AllergenCheck.OTHER_HELPER, AllergenCheck.summary(1)!!, AllergenCheck.summary(3)!!)
        assertTrue(all.none { Regex("\\b(safe|free)\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) })
    }
}

class IngredientTextTest {
    @Test fun `AW-05 a two line list with milk solids on the second line warns`() {
        val text = IngredientText.fromTranscript("Biscuit\nIngredients: wheat flour, sugar,\nmilk solids, salt\nNutrition per 100 g\nEnergy 450 kcal")!!
        assertEquals("wheat flour, sugar, milk solids, salt", text)
        assertTrue(AllergenCheck.check(setOf("milk"), "", AllergenFood("Biscuit", ingredients = listOf(text), packaged = true)).warns)
    }

    @Test fun `AW-05 statements elsewhere in the transcript are kept`() {
        assertEquals("oats\nContains: nut\nMay contain milk",
            IngredientText.fromTranscript("Ingredients: oats\nNet weight 200 g\nContains: nut\nMay contain milk"))
        assertEquals(null, IngredientText.fromTranscript("Energy 100 kcal"))
    }

    @Test fun `AW-06 a factory statement alone is not a list`() {
        val report = AllergenCheck.check(setOf("fish"), "", AllergenFood("Bar",
            ingredients = listOf("Manufactured in a facility that processes milk"), packaged = true))
        assertEquals(listOf(AllergenCheck.NOT_CHECKED), report.lines.map { it.text })
    }
}
