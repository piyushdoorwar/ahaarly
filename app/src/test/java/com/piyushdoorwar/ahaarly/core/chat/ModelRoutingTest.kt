package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelRoutingTest {
    private val models = listOf(
        ClaudeModel("claude-opus-5-5", "Claude Opus 5.5", true),
        ClaudeModel("claude-sonnet-9-9", "Future Sonnet", false),
        ClaudeModel("claude-sonnet-5-5", "Claude Sonnet 5.5", true),
        ClaudeModel("claude-haiku-5-5", "Claude Haiku 5.5", true),
        ClaudeModel("claude-haiku-4-5", "Claude Haiku 4.5", false),
    )

    @Test
    fun `MR-03 typed messages go to the fast tier`() {
        val route = ModelRouting.chat(models, newPhotos = false)
        assertEquals("claude-haiku-5-5", route.model)
        assertEquals(RouteReason.TEXT, route.reason)
        assertEquals("medium", route.effort)
    }

    @Test
    fun `MR-03 a turn with photos goes to the deep tier`() {
        val route = ModelRouting.chat(models, newPhotos = true)
        assertEquals("claude-sonnet-5-5", route.model)
        assertEquals(RouteReason.PHOTO, route.reason)
    }

    @Test
    fun `MR-05 escalation goes deep even without photos`() {
        val route = ModelRouting.chat(models, newPhotos = false, escalation = true)
        assertEquals(ModelTier.DEEP, route.tier)
        assertEquals(RouteReason.ESCALATION, route.reason)
    }

    @Test
    fun `MR-02 skips models without required capabilities and falls back without a list`() {
        assertEquals("claude-sonnet-5-5", ModelRouting.model(models, ModelTier.DEEP))
        assertEquals(ModelRouting.FAST_FALLBACK, ModelRouting.model(emptyList(), ModelTier.FAST))
        assertEquals(ModelRouting.DEEP_FALLBACK, ModelRouting.model(emptyList(), ModelTier.DEEP))
    }

    @Test
    fun `MR-02 a list cached before capabilities counts as usable`() {
        val old = listOf(ClaudeModel("claude-haiku-5-5", "Claude Haiku 5.5"))
        assertEquals("claude-haiku-5-5", ModelRouting.model(old, ModelTier.FAST))
    }

    @Test
    fun `MR-06 titles use the fast tier at low effort`() {
        val route = ModelRouting.title(models)
        assertEquals("claude-haiku-5-5", route.model)
        assertEquals("low", route.effort)
        assertEquals(RouteReason.TITLE, route.reason)
    }
}
