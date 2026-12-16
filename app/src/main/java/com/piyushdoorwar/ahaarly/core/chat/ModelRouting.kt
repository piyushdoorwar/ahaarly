package com.piyushdoorwar.ahaarly.core.chat

enum class ModelTier { FAST, DEEP }

/** MR-08: why a request went to its model, stored with each usage row. */
enum class RouteReason(val key: String) { TEXT("text"), PHOTO("photo"), ESCALATION("escalation"), TITLE("title") }

data class Route(val model: String, val effort: String, val tier: ModelTier, val reason: RouteReason)

/** MR-01..MR-08: the app picks the model and effort; the user does not. */
object ModelRouting {
    const val FAST_FALLBACK = "claude-haiku-5-5"
    const val DEEP_FALLBACK = "claude-sonnet-5-5"

    /** HA-03: model IDs are pinned in the app and never discovered at runtime. */
    fun model(tier: ModelTier): String =
        if (tier == ModelTier.FAST) FAST_FALLBACK else DEEP_FALLBACK

    /** MR-03, MR-05, MR-06: photos in the new turn or an escalation go deep; everything else fast. */
    fun chat(newPhotos: Boolean, escalation: Boolean = false): Route = when {
        escalation -> Route(model(ModelTier.DEEP), "medium", ModelTier.DEEP, RouteReason.ESCALATION)
        newPhotos -> Route(model(ModelTier.DEEP), "medium", ModelTier.DEEP, RouteReason.PHOTO)
        else -> Route(model(ModelTier.FAST), "medium", ModelTier.FAST, RouteReason.TEXT)
    }

    /** MR-06: chat titles on the fast tier at low effort. */
    fun title(): Route = Route(model(ModelTier.FAST), "low", ModelTier.FAST, RouteReason.TITLE)
}
