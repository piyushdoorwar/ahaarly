package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.Serializable

/**
 * One entry of the cached Models API list. [usable] is false when the model lacks something
 * Ahaarly sends (images, strict tools, effort); null on lists cached before capabilities
 * were read, which are treated as usable until the next refresh (MR-02).
 */
@Serializable
data class ClaudeModel(val id: String, val name: String, val usable: Boolean? = null)

enum class ModelTier { FAST, DEEP }

/** MR-08: why a request went to its model, stored with each usage row. */
enum class RouteReason(val key: String) { TEXT("text"), PHOTO("photo"), ESCALATION("escalation"), TITLE("title") }

data class Route(val model: String, val effort: String, val tier: ModelTier, val reason: RouteReason)

/** MR-01..MR-08: the app picks the model and effort; the user does not. */
object ModelRouting {
    const val FAST_FALLBACK = "claude-haiku-5-5"
    const val DEEP_FALLBACK = "claude-sonnet-5-5"

    /** MR-02: the newest usable model of the tier's family; the Models API lists newest first. */
    fun model(models: List<ClaudeModel>, tier: ModelTier): String {
        val family = if (tier == ModelTier.FAST) "claude-haiku-" else "claude-sonnet-"
        return models.firstOrNull { it.id.startsWith(family) && it.usable != false }?.id
            ?: if (tier == ModelTier.FAST) FAST_FALLBACK else DEEP_FALLBACK
    }

    /** MR-03, MR-05, MR-06: photos in the new turn or an escalation go deep; everything else fast. */
    fun chat(models: List<ClaudeModel>, newPhotos: Boolean, escalation: Boolean = false): Route = when {
        escalation -> Route(model(models, ModelTier.DEEP), "medium", ModelTier.DEEP, RouteReason.ESCALATION)
        newPhotos -> Route(model(models, ModelTier.DEEP), "medium", ModelTier.DEEP, RouteReason.PHOTO)
        else -> Route(model(models, ModelTier.FAST), "medium", ModelTier.FAST, RouteReason.TEXT)
    }

    /** MR-06: chat titles on the fast tier at low effort. */
    fun title(models: List<ClaudeModel>): Route =
        Route(model(models, ModelTier.FAST), "low", ModelTier.FAST, RouteReason.TITLE)
}
