package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRoutingTest {
    @Test
    fun `HA-03 typed messages use the pinned fast model`() {
        val route = ModelRouting.chat(newPhotos = false)
        assertEquals("claude-haiku-5-5", route.model)
        assertEquals(RouteReason.TEXT, route.reason)
        assertEquals("medium", route.effort)
    }

    @Test
    fun `MR-10 a turn with photos uses the pinned fast model`() {
        val route = ModelRouting.chat(newPhotos = true)
        assertEquals("claude-haiku-5-5", route.model)
        assertEquals(RouteReason.PHOTO, route.reason)
    }

    @Test
    fun `MR-13 an escalation is the fast model at high effort for typed and photo messages`() {
        val second = Route("claude-haiku-5-5", "high", ModelTier.FAST, RouteReason.ESCALATION)
        for (photos in listOf(true, false)) assertEquals(second, ModelRouting.chat(newPhotos = photos, escalation = true))
    }

    @Test
    fun `MR-13 no route the app ships names the deep model`() {
        val chats = listOf(true, false).flatMap { photos -> listOf(true, false).flatMap { escalation ->
            PhotoKind.entries.map { ModelRouting.chat(photos, escalation, it) } } }
        val routes = chats + chats.map { ModelRouting.requestedLabel(it) } + ModelRouting.title()
        routes.forEach { assertEquals(ModelRouting.FAST_FALLBACK, it.model); assertEquals(ModelTier.FAST, it.tier) }
        // Nothing else in the app builds a route or picks the deep model for itself.
        val named = java.io.File("src/main/java").walk().filter { it.extension == "kt" && it.name != "ModelRouting.kt" }
            .filter { file -> file.readText().let { "DEEP_FALLBACK" in it || "ModelTier.DEEP" in it || Regex("\\bRoute\\(").containsMatchIn(it) } }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), named)
    }

    @Test
    fun `HA-03 model routing is pinned and does not depend on server discovery`() {
        assertEquals("claude-haiku-5-5", ModelRouting.model(ModelTier.FAST))
        assertEquals("claude-sonnet-5-5", ModelRouting.model(ModelTier.DEEP))
    }

    @Test
    fun `MR-06 titles use the fast tier at low effort`() {
        val route = ModelRouting.title()
        assertEquals("claude-haiku-5-5", route.model)
        assertEquals("low", route.effort)
        assertEquals(RouteReason.TITLE, route.reason)
    }

    @Test
    fun `MR-10 MR-12 both photo kinds ship on the fast model`() {
        assertTrue(ModelRouting.MEAL_PHOTOS_ON_FAST)
        assertTrue(ModelRouting.LABEL_PHOTOS_ON_FAST)
        assertEquals(PhotoRouting(mealOnFast = true, labelOnFast = true), PhotoRouting.SHIPPED)
        val photo = Route("claude-haiku-5-5", "medium", ModelTier.FAST, RouteReason.PHOTO)
        PhotoKind.entries.forEach { assertEquals(photo, ModelRouting.chat(newPhotos = true, kind = it)) }
        assertEquals(photo, ModelRouting.requestedLabel(ModelRouting.chat(newPhotos = false)))
    }

    @Test
    fun `MR-12 routing table for each constant`() {
        // Columns: meal on fast, label on fast, then the tier of a meal, a label and an unknown photo.
        val fast = ModelTier.FAST
        val deep = ModelTier.DEEP
        val table = listOf(
            listOf(false, false, deep, deep, deep),
            listOf(true, false, fast, deep, deep),
            listOf(false, true, deep, fast, deep),
            listOf(true, true, fast, fast, fast),
        )
        for (row in table) {
            val photos = PhotoRouting(row[0] as Boolean, row[1] as Boolean)
            PhotoKind.entries.zip(row.drop(2)).forEach { (kind, tier) ->
                val route = ModelRouting.chat(newPhotos = true, kind = kind, photos = photos)
                assertEquals("$photos $kind", tier, route.tier)
                assertEquals(ModelRouting.model(tier as ModelTier), route.model)
                assertEquals("medium", route.effort)
                assertEquals(RouteReason.PHOTO, route.reason)
            }
            // A requested label photo (LR-08) follows the label result.
            assertEquals(row[3], ModelRouting.requestedLabel(ModelRouting.chat(newPhotos = false), photos).tier)
            // Text and escalation do not depend on the result.
            assertEquals(RouteReason.TEXT, ModelRouting.chat(newPhotos = false, photos = photos).reason)
            assertEquals(fast, ModelRouting.chat(newPhotos = false, photos = photos).tier)
            val escalated = ModelRouting.chat(newPhotos = true, escalation = true, kind = PhotoKind.MEAL, photos = photos)
            assertEquals(Route("claude-haiku-5-5", "high", fast, RouteReason.ESCALATION), escalated)
            // MR-05, MR-13: a label photo asked for on the second try stays part of it.
            assertEquals(escalated, ModelRouting.requestedLabel(escalated, photos))
        }
    }

    @Test
    fun `MR-12 a photo message on fast escalates once after its corrections and never from deep`() {
        val photo = ModelRouting.chat(newPhotos = true, kind = PhotoKind.MEAL)
        val budget = SkillLimits.CorrectionBudget()
        repeat(SkillLimits.MAX_CORRECTIONS) { assertFalse(budget.reject(photo).escalate) }
        assertTrue(budget.reject(photo).escalate)
        val last = budget.reject(ModelRouting.chat(newPhotos = false, escalation = true))
        assertFalse(last.escalate)
        assertTrue(last.stop)
        assertTrue(budget.reject(photo).fail)
        // MR-13: also once when the route after the second try no longer says that it was one.
        val lost = SkillLimits.CorrectionBudget()
        assertEquals(listOf(false, false, true, false), (1..4).map { lost.reject(photo).escalate })
        val onDeep = ModelRouting.chat(newPhotos = true, photos = PhotoRouting(mealOnFast = false, labelOnFast = false))
        val deep = SkillLimits.CorrectionBudget()
        repeat(4) { assertFalse(deep.reject(onDeep).escalate) }
    }
}
