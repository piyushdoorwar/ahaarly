package com.piyushdoorwar.ahaarly.core.allergen

import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Black-box acceptance tests for spec 45. All foods are invented. */
class AllergenAcceptanceTest {
    private val none = "None of your allergies found in the ingredients we read. Check the pack."
    private val unchecked = "Allergens not checked. Check the pack."
    private val partly = "Ingredients not fully checked. Check the pack."
    private val dishNote = "Dishes and typed foods are checked for allergies by name only, not by ingredients."

    private fun pack(allergy: String, ingredients: String, name: String = "Test pack", other: String = "") =
        AllergenCheck.check(setOf(allergy), other, AllergenFood(name, ingredients = listOf(ingredients), packaged = true))
            .lines.map { it.text }

    private fun dish(allergy: String, name: String) =
        AllergenCheck.check(setOf(allergy), "", AllergenFood(name)).lines.map { it.text }

    private fun label(allergy: String, ocr: String) = AllergenCheck.check(
        setOf(allergy), "",
        AllergenFood("Test pack", ingredients = listOfNotNull(IngredientText.fromTranscript(ocr)), packaged = true),
    ).lines.map { it.text }

    private fun has(a: String, w: String) = "Contains $a, one of your allergies (ingredients: $w)"
    private fun stated(a: String, w: String) = "Contains $a, one of your allergies (the pack says Contains: $w)"
    private fun may(a: String, w: String) =
        "The pack says it may contain $w. ${a.replaceFirstChar(Char::uppercase)} is one of your allergies."
    private fun nameLine(a: String, w: String) = "Looks like $a, one of your allergies (name: $w)"

    @Test fun `AW-22 V1 to V12`() {
        assertEquals(listOf(has("milk", "whey")), pack("milk", "Sugar, whey powder, salt"))
        assertEquals(listOf(none), pack("milk", "Rice, coconut milk, salt"))
        assertEquals(listOf(none), pack("milk", "Peanut butter, cocoa butter"))
        assertEquals(listOf(has("peanuts", "Peanut")), pack("peanuts", "Peanut butter, salt"))
        assertEquals(may("milk", "milk"), pack("milk", "Ingredients: cocoa. May contain milk.").first())
        assertEquals(listOf(none), pack("milk", "Free from milk, egg and soy.\noats, salt"))
        assertEquals(listOf(has("egg", "egg white")), pack("egg", "No added egg. Ingredients: wheat flour, egg white"))
        assertEquals(listOf(none), pack("gluten", "Rice atta, ragi atta"))
        assertEquals(listOf(has("wheat or gluten", "Maida")), pack("gluten", "Maida, sugar"))
        assertEquals(
            listOf("Contains nuts. Tree nuts is one of your allergies; check which nut."),
            pack("tree_nuts", "sugar, cocoa\nContains: Nut"),
        )
        assertEquals(listOf(none), pack("peanuts", "Sugar, areca nut, coconut, nutmeg"))
        assertEquals(listOf(has("milk", "दूध")), pack("milk", "चीनी, दूध पाउडर"))
    }

    @Test fun `AW-22 V13 to V25`() {
        assertEquals(listOf(has("milk", "milk solids"), partly), pack("milk", "Sugar, milk solids ("))
        assertEquals(listOf(none), pack("soy", "Emulsifier (322), sugar"))
        assertEquals(listOf(has("sulphites", "223")), pack("sulphites", "Dough conditioner (223)"))
        assertEquals(listOf(none), pack("sulphites", "Energy 223 kcal", "Energy 223 kcal"))
        assertEquals(listOf(nameLine("milk", "Paneer")), dish("milk", "Paneer tikka"))
        for ((allergy, name) in listOf("milk" to "Dal tadka", "gluten" to "Bajra roti")) {
            val report = AllergenCheck.check(setOf(allergy), "", AllergenFood(name))
            assertTrue(report.lines.isEmpty())
            assertTrue(report.dishUnmatched)
            assertFalse(report.warns)
        }
        assertEquals(listOf(nameLine("milk", "Milk"), partly), pack("milk", "", "Toned Milk"))
        assertEquals(listOf(has("kiwi", "kiwi")), pack("other", "kiwi pulp", other = "kiwi, ajinomoto"))
        assertTrue(pack("other", "sugar").single().startsWith("Allergens not checked for your Other allergy."))
        assertEquals(listOf(none), pack("fish", "Fishless seasoning, salt"))
        assertEquals(may("milk", "milk"), pack("milk", "Not suitable for people with milk allergy").first())
        assertTrue(AllergenCheck.check(emptySet(), "", AllergenFood("Milk", ingredients = listOf("milk"), packaged = true)).lines.isEmpty())
    }

    @Test fun `AW-07 AW-10 realistic Indian and international lists warn`() {
        val cases = listOf(
            "milk" to "Refined Wheat Flour (Maida), Sugar, Edible Vegetable Oil, Milk Solids (12.5%), Emulsifiers [322, 471]",
            "milk" to "SUGAR, COCOA SOLIDS, **MILK** SOLIDS*",
            "milk" to "Sugar, _milk_ powder",
            "milk" to "Sugar, skimmed-milk powder",
            "milk" to "Coconut milk, milk solids",
            "milk" to "Cocoa butter, butter",
            "milk" to "Lactose free toned milk",
            "milk" to "No added sugar\nIngredients: Milk solids, cocoa",
            "milk" to "Sugar, no added colour, milk",
            "milk" to "No added preservatives, milk solids",
            "gluten" to "Gluten free oats",
            "gluten" to "Glucose syrup (wheat)",
            "gluten" to "Wheat maltodextrin, wheat flour",
            "soy" to "Emulsifier (Soya Lecithin)",
            "peanuts" to "Sugar, groundnuts",
            "fish" to "Anchovies, capers",
            "egg" to "Eggplant, eggs",
            "sesame" to "तिल, गुड़",
            "mustard" to "राई, नमक",
            "egg" to "अंडा, नमक",
        )
        for ((allergy, list) in cases) {
            val report = AllergenCheck.check(setOf(allergy), "", AllergenFood("Test pack", ingredients = listOf(list), packaged = true))
            assertTrue("$allergy: $list -> ${report.lines}", report.warns && report.lines.first().text.startsWith("Contains "))
        }
    }

    @Test fun `AW-10 sulphite additive numbers in Indian forms`() {
        for (list in listOf(
            "Preservative (INS 223)", "Preservative (INS223)", "Preservative (E-223)", "Preservative [223]",
            "Preservatives (211, 223)", "Preservative (211 & 223)", "Flour treatment agent (223)",
            "Antioxidants (223, 300)", "Raising agents (500(ii)), Improver (1100, 223)", "E220, sugar",
            "Preservative (E202, E224)", "Preservative (INS 220)", "Preservative (INS 228)",
        )) assertTrue(list, pack("sulphites", list).first().startsWith("Contains sulphites"))
        for (list in listOf("Preservative (219)", "Preservative (229)", "Acidity regulator (330)", "Net weight 225 g"))
            assertEquals(list, listOf(none), pack("sulphites", list))
    }

    @Test fun `AW-05 label OCR keeps wrapped lines and statements`() {
        assertEquals(listOf(has("milk", "milk solids")), label("milk", "INGREDIENTS: Wheat flour, sugar,\nmilk solids, salt"))
        assertEquals(listOf(has("milk", "Whey")), label("milk", "Ingredients\nSugar, cocoa,\nWhey\nProtein Concentrate, salt"))
        assertEquals(
            listOf(has("sulphites", "sulphur dioxide")),
            label("sulphites", "Ingredients: apricots, sulphur\ndioxide."),
        )
        val tail = "Ingredients: cocoa, sugar.\nNutritional Information\nEnergy 400 kcal\n"
        assertEquals(stated("milk", "Milk"), label("milk", tail + "Allergen Information: Contains Milk.").first())
        assertEquals(may("milk", "MILK"), label("milk", tail + "MAY CONTAIN MILK.").first())
        assertEquals(stated("milk", "Milk"), label("milk", "Ingredients: cocoa.\nContains Wheat,\nMilk and Soy.").first())
        assertEquals(stated("milk", "Milk"), label("milk", "Ingredients: cocoa.\nContains:\nMilk, Wheat").first())
        assertEquals(may("milk", "milk"), label("milk", "Ingredients: cocoa.\nMay contain traces of\nmilk and nuts.").first())
        assertEquals(listOf(unchecked), label("milk", "MILK CHOCOLATE\nNet wt 40 g"))
    }

    @Test fun `AW-05 AW-07 a phrase wrapped over two lines in typed or catalog text still warns`() {
        // Ingredients are multi-line (AW-13); a wrapped phrase must not read as "none found".
        assertTrue(pack("sulphites", "Apricots, sulphur\ndioxide").first().startsWith("Contains sulphites"))
    }

    @Test fun `AW-03 strongest evidence only, one line per allergy, at most three words`() {
        assertEquals(listOf(has("milk", "whey")), pack("milk", "whey. May contain milk.", "Paneer crisps"))
        assertEquals(
            listOf("Contains milk, one of your allergies (ingredients: milk, whey, ghee and 2 more)"),
            pack("milk", "milk, whey, ghee, paneer, curd"),
        )
        val two = AllergenCheck.check(setOf("milk", "egg"), "", AllergenFood("x", ingredients = listOf("milk, egg"), packaged = true))
        assertEquals(2, two.lines.size)
        assertEquals(listOf(unchecked), pack("milk", "", "Ketchup"))
    }

    @Test fun `AW-06 unreadable or partial lists are never reported as checked`() {
        for (list in listOf("Sugar, salt,", "Sugar and", "sugar, salt (", "sugar, salt ((iodised)", "", "   ",
            "சர்க்கரை, உப்பு, எண்ணெய்", "Contains: Wheat"))
            assertEquals(list, listOf(unchecked), pack("milk", list))
    }

    @Test fun `AW-09 negations hide only their own words`() {
        assertEquals(listOf(none), pack("milk", "Contains no milk. Sugar."))
        assertEquals(listOf(none), pack("egg", "No egg or milk. Flour."))
        assertEquals(listOf(none), pack("peanuts", "Peanut-free. Sugar."))
        assertEquals(has("milk", "milk"), pack("milk", "Free from egg.\nSugar, milk").first())
        assertEquals(may("milk", "milk"), pack("milk", "Not free from milk. Sugar.").first())
    }

    @Test fun `AW-11 other terms`() {
        assertEquals(listOf("kiwi", "banana", "fig"), AllergenCheck.otherTerms("kiwi; banana and fig, ab"))
        assertEquals(10, AllergenCheck.otherTerms((1..14).joinToString(",") { "term$it" }).size)
        assertTrue(pack("future_allergy", "sugar").single().startsWith("Allergens not checked for your Other allergy"))
        assertFalse(pack("future_allergy", "sugar").single().contains("Describe it"))
    }

    @Test fun `AW-04 packaged or dish`() {
        assertTrue(MyFood(name = "x", barcode = "8900000000000").isPackaged)
        assertTrue(MyFood(name = "x", source = MyFoodSource.LABEL_PHOTO).isPackaged)
        assertTrue(MyFood(name = "x", source = MyFoodSource.WEB_SEARCH).isPackaged)
        assertTrue(MyFood(name = "x", brand = "Example", size = "100 g").isPackaged)
        assertFalse(MyFood(name = "x", brand = "Example").isPackaged)
        assertFalse(MyFood(name = "x", source = MyFoodSource.AI_ESTIMATE).isPackaged)
        assertFalse(MyFood(name = "x", source = MyFoodSource.MANUAL).isPackaged)
    }

    @Test fun `AW-13 AW-21 ingredients survive serialisation and old records have none`() {
        val food = MyFood(name = "Test bar", ingredients = "Sugar,\nदूध पाउडर")
        assertEquals(food.ingredients, Json.decodeFromString<MyFood>(Json.encodeToString(MyFood.serializer(), food)).ingredients)
        assertEquals(null, Json.decodeFromString<MyFood>("""{"name":"Old food"}""").ingredients)
        val long = "sugar, ".repeat(700) + "milk"
        assertEquals(listOf(has("milk", "milk")), pack("milk", long))
    }

    @Test fun `AW-14 AW-15 AW-16 wording never promises safety`() {
        assertEquals("1 item may have one of your allergies", AllergenCheck.summary(1))
        assertEquals("2 items may have your allergies", AllergenCheck.summary(2))
        assertEquals(null, AllergenCheck.summary(0))
        for (text in listOf(none, unchecked, partly, dishNote, AllergenCheck.summary(1)!!))
            assertFalse(text, Regex("\\b(safe|free)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text))
    }

    @Test fun `AW-21 static prompt forbids assurance`() {
        val prompt = RequestPlan.system().toString().lowercase()
        assertTrue(Regex("never (say|state)[^.]*\\bsafe\\b").containsMatchIn(prompt))
        assertTrue(prompt.contains("check the pack"))
    }
}
