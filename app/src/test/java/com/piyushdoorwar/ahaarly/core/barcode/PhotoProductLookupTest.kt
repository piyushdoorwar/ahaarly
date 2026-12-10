package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class PhotoProductLookupTest {
    private val code = "04006381333931"
    private val other = "05901234123457"
    private val food = MyFood(name = "Example drink", barcode = code, portion = 100.0, unit = "ml",
        nutrients = NutrientCatalog.required.associate { it.key to 10.0 })

    @Test fun `PK-04 duplicate decoded codes identify one pack and every photo is scanned`() = runBlocking {
        val seen = mutableListOf<Int>()
        val result = requireNotNull(PhotoProductLookup.resolve(listOf(1, 2, 3), "", {
            seen += it
            if (it == 1) setOf("4006381333931") else if (it == 2) setOf(code) else emptySet()
        }, { null }, { null }))
        assertEquals(listOf(1, 2, 3), seen)
        assertEquals(Captured(code, CaptureSource.PHOTO_BARCODE), result.barcode)
        assertFalse(result.withholdPhotos)
    }

    @Test fun `PK-04 no code multiple codes and invalid codes do not trigger lookup`() = runBlocking {
        for (codes in listOf(emptySet(), setOf(code, other), setOf("4006381333932"))) {
            assertNull(PhotoProductLookup.resolve(listOf(1), "", { codes }, { error("local lookup") }, { error("catalog lookup") }))
        }
    }

    @Test fun `PK-04 one failed scan does not associate another photo automatically`() = runBlocking {
        val seen = mutableListOf<Int>()
        assertNull(PhotoProductLookup.resolve(listOf(1, 2, 3), "", {
            seen += it
            if (it == 2) error("scan failed") else setOf(code)
        }, { error("local lookup") }, { error("catalog lookup") }))
        assertEquals(listOf(1, 2, 3), seen)
    }

    @Test fun `PK-05 saved hit wins and photos are withheld`() = runBlocking {
        val result = requireNotNull(PhotoProductLookup.resolve(listOf(1), "log 100 ml", { setOf(code) }, {
            assertEquals(code, it)
            FoodReference("saved-1", food)
        }, { error("catalog must not be queried") }))
        assertEquals(food, result.food)
        assertEquals("saved-1", result.savedRef)
        assertTrue(result.withholdPhotos)
        assertTrue(PhotoProductLookup.withholdsPhotos(result.header + "\nProduct facts"))
        assertEquals("saved-1", PhotoProductLookup.savedRef(result.header))
        assertEquals(code, PhotoProductLookup.barcode(result.header))
    }

    @Test fun `PK-05 catalog hit follows saved miss`() = runBlocking {
        val calls = mutableListOf<String>()
        val result = requireNotNull(PhotoProductLookup.resolve(listOf(1), "log it", { setOf(code) }, {
            calls += "saved"; null
        }, { calls += "catalog"; food }))
        assertEquals(listOf("saved", "catalog"), calls)
        assertEquals(food, result.food)
        assertTrue(result.withholdPhotos)
        assertNull(result.savedRef)
    }

    @Test fun `PK-05 miss incomplete result and offline retain photos`() = runBlocking {
        for (remote in listOf(null, food.copy(nutrients = emptyMap()), food.copy(barcode = other))) {
            val result = requireNotNull(PhotoProductLookup.resolve(listOf(1), "", { setOf(code) }, { null }, { remote }))
            assertNull(result.food)
            assertFalse(result.withholdPhotos)
        }
        val offline = requireNotNull(PhotoProductLookup.resolve(listOf(1), "", { setOf(code) }, { null }, { error("offline") }))
        assertFalse(offline.withholdPhotos)
        assertEquals(code, offline.barcode.value)
    }

    @Test fun `PK-05 explicit label requests retain original photos`() = runBlocking {
        for (text in listOf("Read the label", "What are the ingredients?", "Compare this packaging", "What does it say?")) {
            val result = requireNotNull(PhotoProductLookup.resolve(listOf(1), text, { setOf(code) }, { null }, { food }))
            assertEquals(food, result.food)
            assertFalse(result.withholdPhotos)
            assertFalse(PhotoProductLookup.withholdsPhotos(result.header))
        }
    }

    @Test fun `PK-05 cancellation is never converted to a miss`() = runBlocking {
        assertTrue(runCatching { PhotoProductLookup.resolve(listOf(1), "", { throw CancellationException() }, { null }, { null }) }.exceptionOrNull() is CancellationException)
        assertTrue(runCatching { PhotoProductLookup.resolve(listOf(1), "", { setOf(code) }, { null }, { throw CancellationException() }) }.exceptionOrNull() is CancellationException)
        assertFalse(PhotoProductLookup.withholdsPhotos("Food day: today\nApp photo barcode: $code; withheld; saved-1"))
    }
}
