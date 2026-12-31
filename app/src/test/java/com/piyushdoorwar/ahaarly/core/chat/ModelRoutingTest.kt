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
    fun `HA-03 a turn with photos uses the pinned deep model`() {
        val route = ModelRouting.chat(newPhotos = true)
        assertEquals("claude-sonnet-5-5", route.model)
        assertEquals(RouteReason.PHOTO, route.reason)
    }

    @Test
    fun `MR-05 escalation goes deep even without photos`() {
        val route = ModelRouting.chat(newPhotos = false, escalation = true)
        assertEquals(ModelTier.DEEP, route.tier)
        assertEquals(RouteReason.ESCALATION, route.reason)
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
    fun `MR-10 MR-12 both photo kinds ship on the deep model`() {
        assertFalse(ModelRouting.MEAL_PHOTOS_ON_FAST)
        assertFalse(ModelRouting.LABEL_PHOTOS_ON_FAST)
        assertEquals(PhotoRouting(mealOnFast = false, labelOnFast = false), PhotoRouting.SHIPPED)
        val today = Route("claude-sonnet-5-5", "medium", ModelTier.DEEP, RouteReason.PHOTO)
        PhotoKind.entries.forEach { assertEquals(today, ModelRouting.chat(newPhotos = true, kind = it)) }
        assertEquals(today, ModelRouting.requestedLabel(ModelRouting.chat(newPhotos = false)))
        assertEquals(today, ModelRouting.requestedLabel(ModelRouting.chat(newPhotos = false, escalation = true)))
    }

    @Test
    fun `MR-12 routing table for each photo test result`() {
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
            assertEquals(Route("claude-sonnet-5-5", "medium", deep, RouteReason.ESCALATION), escalated)
            // MR-05: after an escalation a label photo cannot take the message back to fast.
            assertEquals(deep, ModelRouting.requestedLabel(escalated, photos).tier)
        }
    }

    @Test
    fun `MR-12 a photo message on fast escalates once after its corrections and never from deep`() {
        val both = PhotoRouting(mealOnFast = true, labelOnFast = true)
        val photo = ModelRouting.chat(newPhotos = true, kind = PhotoKind.MEAL, photos = both)
        val budget = SkillLimits.CorrectionBudget()
        repeat(SkillLimits.MAX_CORRECTIONS) { assertFalse(budget.reject(photo).escalate) }
        assertTrue(budget.reject(photo).escalate)
        val last = budget.reject(ModelRouting.chat(newPhotos = false, escalation = true))
        assertFalse(last.escalate)
        assertTrue(last.stop)
        val shipped = SkillLimits.CorrectionBudget()
        repeat(4) { assertFalse(shipped.reject(ModelRouting.chat(newPhotos = true)).escalate) }
    }
}
