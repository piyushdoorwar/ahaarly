package com.piyushdoorwar.ahaarly.data.prefs

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSave
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodSessionStoreTest {
    @Test fun `RSI-06 confirmed save rotates only deferred photos into an independent session`() {
        val dir = Files.createTempDirectory("independent-packs").toFile()
        try {
            val store = FoodSessionStore(dir)
            val old = SavedFoodSession("first", draftText = "first 20 g", turns = listOf(
                SavedFoodTurn(1, true, "First pack", "[]", listOf("first.jpg"))),
                food = MyFood(name = "First", barcode = "04006381333931"), hasProposal = true,
                catalogBarcode = "04006381333931", catalogLabelPhoto = "first.jpg", catalogLabelReady = true,
                userFacts = setOf("pack_size"), remainingPhotos = listOf("second.jpg"), referenceText = "Two packs")
            store.save(old)
            assertEquals(setOf("first.jpg"), store.finishSessionIf("first")?.photoNames)
            val next = requireNotNull(FoodSessionStore(dir).load())
            assertTrue(next.id != old.id)
            assertEquals(listOf("second.jpg"), next.draftPhotos)
            assertEquals("Two packs", next.referenceText)
            assertEquals("", next.draftText)
            assertEquals(MyFood(), next.food)
            assertNull(next.catalogBarcode)
            assertFalse(next.catalogLabelReady)
            assertTrue(next.turns.isEmpty() && next.userFacts.isEmpty())
            assertNull(store.finishSessionIf("first"))
            assertEquals(next, store.load())
        } finally { dir.deleteRecursively() }
    }

    @Test fun `RSI-05 MF-17 exact reviewed save survives restart independently of an AI draft`() {
        val dir = Files.createTempDirectory("reviewed-food-save").toFile()
        try {
            val draft = SavedFoodSession("session", draftText = "Invented unfinished draft")
            val food = MyFood(name = "Invented snack", portion = 100.0, unit = "g", nutrients = mapOf("kcal" to 10.0))
            val review = ReviewedFoodSave("operation", "record", food, original = food.copy(name = "Original"),
                sourceAction = "action", sessionId = "session", ownerId = "fixture-owner", turnOffSharing = true)
            val store = FoodSessionStore(dir)
            store.save(draft)
            store.saveReviewedSave(review)
            val reopened = FoodSessionStore(dir)
            assertEquals(review, reopened.loadReviewedSave())
            assertEquals(draft, reopened.load())
            assertNull(reopened.clearSessionIf("different-session"))
            assertEquals(draft, reopened.load())
            reopened.saveReviewedSave(null)
            assertNull(FoodSessionStore(dir).loadReviewedSave())
            assertEquals(draft, reopened.load())
            assertEquals(draft, reopened.clearSessionIf("session"))
            assertNull(reopened.load())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `FR-05 a failed message and its reason survive resuming My Foods`() {
        val dir = Files.createTempDirectory("failed-food-session").toFile()
        try {
            val failed = SavedFoodTurn(1, true, "Invented label", "[]", listOf("label.jpg"),
                id = "failed", unanswered = true, replyFailure = "auth")
            val newer = SavedFoodTurn(2, true, "Invented oats", "[]", id = "newer")
            val answer = SavedFoodTurn(3, false, "Oats draft", "[]", id = "reply")
            val saved = SavedFoodSession("session", turns = listOf(failed, newer, answer))

            FoodSessionStore(dir).save(saved)
            assertEquals(saved, FoodSessionStore(dir).load())

            val interrupted = failed.copy(id = null, unanswered = false, replyFailure = null)
            FoodSessionStore(dir).save(saved.copy(turns = listOf(interrupted, answer.copy(hidden = true))))
            assertEquals(listOf(interrupted.copy(unanswered = true)), FoodSessionStore(dir).load()?.turns)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `MF-Q11 an unfinished session is kept until it is cleared`() {
        val dir = Files.createTempDirectory("session").toFile()
        val store = FoodSessionStore(dir)
        val session = SavedFoodSession(
            id = "s1", turns = listOf(SavedFoodTurn(1, true, "Invented granola label", "[]", listOf("label.jpg"))),
            food = MyFood(name = "Invented granola"), hasProposal = true,
        )
        store.save(session)
        val loaded = FoodSessionStore(dir).load()
        assertEquals("Invented granola", loaded?.food?.name)
        assertEquals(setOf("label.jpg"), loaded?.photoNames)
        store.save(null)
        assertNull(FoodSessionStore(dir).load())
        dir.deleteRecursively()
    }

    @Test
    fun `SC-19 barcode-only draft survives process recreation without AI turns`() {
        val dir = Files.createTempDirectory("barcode-session").toFile()
        try {
            val code = "01234567890128"
            val session = SavedFoodSession("barcode-draft", food = MyFood(name = "Invented oats", barcode = code),
                hasProposal = true, catalogBarcode = code)
            val store = FoodSessionStore(dir)
            store.save(session)
            assertEquals(session, store.load())
            assertFalse(requireNotNull(store.load()).catalogLabelReady)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `MF-Q11 an empty session is not offered for resume`() {
        val dir = Files.createTempDirectory("session").toFile()
        FoodSessionStore(dir).save(SavedFoodSession(id = "empty"))
        assertNull(FoodSessionStore(dir).load())
        dir.deleteRecursively()
    }

    @Test
    fun `SK-27 a food saved per piece without a weight asks for one`() {
        assertTrue(MyFood(name = "Invented bar", portion = 1.0, unit = "piece").needsEquivalent)
        assertFalse(MyFood(name = "Invented bar", portion = 1.0, unit = "piece", equivalent_amount = 30.0, equivalent_unit = "g").needsEquivalent)
        assertFalse(MyFood(name = "Invented oats", portion = 100.0, unit = "g").needsEquivalent)
    }

    @Test
    fun `PK-12 a confirmed scan-only miss survives before the first photo or reply`() {
        val dir = Files.createTempDirectory("scan-first-session").toFile()
        try {
            val code = "04006381333931"
            val session = SavedFoodSession("scanned-pack", food = MyFood(barcode = code),
                catalogBarcode = code, catalogMiss = true)
            assertTrue(session.unfinished)
            assertFalse(session.hasProposal)
            val store = FoodSessionStore(dir)
            store.save(session)
            assertEquals(session, store.load())
            assertTrue(requireNotNull(store.load()).catalogMiss)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `PK-12 an offline scan is resumable but does not become a catalog miss`() {
        val dir = Files.createTempDirectory("offline-scan-session").toFile()
        try {
            val code = "04006381333931"
            val session = SavedFoodSession("offline-pack", food = MyFood(barcode = code), catalogBarcode = code)
            FoodSessionStore(dir).save(session)
            val loaded = requireNotNull(FoodSessionStore(dir).load())
            assertEquals(code, loaded.catalogBarcode)
            assertFalse(loaded.catalogMiss)
        } finally { dir.deleteRecursively() }
    }

    @Test fun `LR-08 OCR withholding and used fallback survive restart`() {
        val dir = Files.createTempDirectory("label-fallback-session").toFile()
        try {
            val turn = SavedFoodTurn(1, true, "", "[]", listOf("label.jpg"), id = "turn",
                unanswered = true, withheldPhotos = true, photoFallbackUsed = true)
            val session = SavedFoodSession("label-session", turns = listOf(turn))
            val store = FoodSessionStore(dir)
            store.save(session)
            assertEquals(session, store.load())
            assertTrue(requireNotNull(store.load()).turns.single().photoFallbackUsed)
        } finally { dir.deleteRecursively() }
    }

    @Test fun `PK-15 user fixed fields survive process recreation`() {
        val dir = Files.createTempDirectory("fixed-capture-facts").toFile()
        try {
            val session = SavedFoodSession("capture", food = MyFood(size = "500 ml", barcode = "04006381333931"),
                catalogBarcode = "04006381333931", userFacts = setOf("pack_size"))
            val store = FoodSessionStore(dir)
            store.save(session)
            assertEquals(session, store.load())
        } finally { dir.deleteRecursively() }
    }
}
