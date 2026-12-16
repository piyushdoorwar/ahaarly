package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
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
}
