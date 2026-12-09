package com.piyushdoorwar.ahaarly.health

import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.NutritionRules
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionMappingTest {
    private fun item(nutrients: Map<String, Double> = emptyMap(), kcal: Double = 250.0) = FoodItem(
        id = "11111111-2222-3333-4444-555555555555",
        name = "Masala oats",
        brand = "Test brand",
        quantity = 1.0,
        unit = "bowl",
        mealType = MealType.BREAKFAST,
        eatenAt = Instant.parse("2026-12-06T03:00:00Z"),
        eatenAtOffset = ZoneOffset.ofHoursMinutes(5, 30),
        kcal = kcal, proteinG = 8.0, carbsG = 40.0, fatG = 6.5, fiberG = 5.0,
        nutrients = nutrients,
        hcVersion = 3,
    )

    @Test fun `02 catalog covers every NutritionRecord nutrient exactly once`() {
        val hcFields = NutritionRecord::class.java.methods
            .filter { it.parameterCount == 0 && (it.returnType == Mass::class.java || it.returnType == Energy::class.java) }
            .map { it.name.removePrefix("get").replaceFirstChar(Char::lowercaseChar) }
            .toSet()
        val catalogFields = NutrientCatalog.all.map { it.hcField }
        assertEquals("duplicate hcField in catalog", catalogFields.size, catalogFields.toSet().size)
        assertEquals(42, hcFields.size)
        assertEquals(hcFields, catalogFields.toSet())
        assertEquals(37, NutrientCatalog.extras.size)
    }

    @Test fun `HC-05 core values, units, time and metadata map onto the record`() {
        val r = NutritionRecordMapper.toRecord(
            item(mapOf("sodium" to 480.0, "vitamin_b12" to 1.2, "sugar" to 3.0, "energy_from_fat" to 58.5)),
        )
        assertEquals("Masala oats (Test brand)", r.name)
        assertEquals(250.0, r.energy!!.inKilocalories, 1e-9)
        assertEquals(8.0, r.protein!!.inGrams, 1e-9)
        assertEquals(40.0, r.totalCarbohydrate!!.inGrams, 1e-9)
        assertEquals(0.48, r.sodium!!.inGrams, 1e-9)
        assertEquals(1.2e-6, r.vitaminB12!!.inGrams, 1e-15)
        assertEquals(3.0, r.sugar!!.inGrams, 1e-9)
        assertEquals(58.5, r.energyFromFat!!.inKilocalories, 1e-9)
        assertNull("unknown stays absent, never zero", r.calcium)
        assertEquals(Instant.parse("2026-12-06T03:01:00Z"), r.endTime)
        assertEquals(ZoneOffset.ofHoursMinutes(5, 30), r.startZoneOffset)
        assertEquals("11111111-2222-3333-4444-555555555555", r.metadata.clientRecordId)
        assertEquals(3L, r.metadata.clientRecordVersion)
    }

    @Test fun `CF-11 review and write use the same name time and nutrient amounts`() {
        val food = item(mapOf("sodium" to 480.0))
        val preview = NutritionRecordMapper.review(food)
        val record = NutritionRecordMapper.toRecord(food)
        assertEquals(preview.name, record.name)
        assertEquals(preview.time.toInstant(), record.startTime)
        assertEquals(preview.time.offset, record.startZoneOffset)
        assertEquals(preview.nutrients.getValue("sodium"), record.sodium!!.inGrams * 1000, 1e-9)
    }

    @Test fun `DH-06 reads all catalog nutrients and preserves absent versus measured zero`() {
        val values = NutrientCatalog.extras.associate { it.key to 1.0 }
        val original = item(values, kcal = 0.0).copy(fiberG = null)
        val read = NutritionRecordMapper.readNutrients(NutritionRecordMapper.toRecord(original))
        assertEquals(original.allValues().keys, read.keys)
        original.allValues().forEach { (key, value) -> assertEquals(value, read.getValue(key), 1e-9) }
        assertNull(read["fiber_g"])
    }

    @Test fun `HC-16 read back checks all core values`() {
        val food = item()
        assertTrue(NutritionRecordMapper.coreMatches(food, NutritionRecordMapper.toRecord(food)))
        assertFalse(NutritionRecordMapper.coreMatches(food, NutritionRecordMapper.toRecord(food.copy(proteinG = 7.0))))
    }

    @Test fun `HC-11 out-of-range values are reported, not clamped`() {
        assertTrue(NutritionRules.violations(item(mapOf("sodium" to 480.0))).isEmpty())
        val v = NutritionRules.violations(item(mapOf("sodium" to 200_000.0, "iron" to -1.0), kcal = Double.NaN))
        assertEquals(setOf("sodium", "iron", "kcal"), v.map { it.nutrient.key }.toSet())
    }

    @Test fun `HC-19 a record's meal type maps back to the same app meal`() {
        MealType.entries.forEach { meal ->
            assertEquals(meal, NutritionRecordMapper.mealOf(NutritionRecordMapper.mealType(meal)))
        }
    }

    @Test fun `HC-06 the same entry keeps one client record id and a higher version replaces it`() {
        val first = NutritionRecordMapper.toRecord(item())
        val again = NutritionRecordMapper.toRecord(item())
        val edited = NutritionRecordMapper.toRecord(item().copy(hcVersion = 4))
        assertEquals(first.metadata.clientRecordId, again.metadata.clientRecordId)
        assertEquals(first.metadata.clientRecordVersion, again.metadata.clientRecordVersion)
        assertEquals(first.metadata.clientRecordId, edited.metadata.clientRecordId)
        assertTrue(edited.metadata.clientRecordVersion > first.metadata.clientRecordVersion)
    }
}
