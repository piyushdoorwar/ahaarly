package com.piyushdoorwar.ahaarly.core.proposal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProposalParserTest {
    private val sample = """
        {"items":[{
            "name":"Invented millet bowl","quantity":1,"unit":"bowl","meal_type":"lunch",
            "kcal":348.51,"protein_g":9.13,"carbs_g":44.45,"fat_g":11,"fiber_g":4,
            "extra_nutrients":[{"nutrient":"sodium","amount":211.26},{"nutrient":"obsolete","amount":10},
                               {"nutrient":"sodium","amount":499},{"nutrient":"protein_g","amount":99}],
            "confidence":"medium","eaten_at_local":null,"note":null
        }]}
    """.trimIndent()

    @Test fun `CL-06 rounds estimates and drops duplicate and unknown extras`() {
        val meal = ProposalParser.parse(sample).single()
        assertEquals(349.0, requireNotNull(meal.kcal), 0.0)
        assertEquals(9.1, requireNotNull(meal.protein), 0.0)
        assertEquals(44.5, requireNotNull(meal.carbs), 0.0)
        assertEquals(mapOf("sodium" to 211.3), meal.extras)
        assertTrue(ProposalParser.parse("""{"items":[]}""").isEmpty())
    }

    @Test fun `CL-06 rejects negative and nonfinite estimates`() {
        assertThrows(IllegalArgumentException::class.java) { ProposalParser.parse(sample.replace("348.51", "-1")) }
        assertThrows(IllegalArgumentException::class.java) { ProposalParser.parse(sample.replace("348.51", "1e999")) }
    }

    @Test fun `a saved food carries its reference and date without estimated macros`() {
        val row = ProposalParser.parse("""
            {"items":[{"name":"Saved bowl","quantity":170,"unit":"g","meal_type":"lunch",
             "kcal":null,"protein_g":null,"carbs_g":null,"fat_g":null,"fiber_g":null,"extra_nutrients":[],
             "confidence":"high","my_food_id":"saved-1","food_date":"2026-01-01"}]}
        """.trimIndent()).single()
        assertEquals("saved-1", row.myFoodId)
        assertEquals("2026-01-01", row.foodDate.toString())
        assertEquals(null, row.kcal)
        assertEquals(null, row.fibre)
    }

    @Test fun `PK-06 parses structured label facts without changing old proposals`() {
        assertEquals(null, ProposalParser.parse(sample).single().label)
        val explicitNull = sample.replace("\"confidence\":\"medium\"", "\"label\":null,\"confidence\":\"medium\"")
        assertEquals(null, ProposalParser.parse(explicitNull).single().label)
        val withLabel = sample.replace("\"confidence\":\"medium\"",
            """"label":{"name":"Example pack","basis":"g","per_100":[{"nutrient":"kcal","amount":348.51}]},"confidence":"medium"""")
        val label = requireNotNull(ProposalParser.parse(withLabel).single().label)
        assertEquals("Example pack", label.name)
        assertEquals(null, label.brand)
        assertEquals(mapOf("kcal" to 348.51), label.values())
    }
}
