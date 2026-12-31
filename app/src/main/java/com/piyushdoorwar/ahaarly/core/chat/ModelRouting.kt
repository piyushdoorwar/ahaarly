package com.piyushdoorwar.ahaarly.core.chat

enum class ModelTier { FAST, DEEP }

/** MR-08: why a request went to its model, stored with each usage row. */
enum class RouteReason(val key: String) { TEXT("text"), PHOTO("photo"), ESCALATION("escalation"), TITLE("title") }

data class Route(val model: String, val effort: String, val tier: ModelTier, val reason: RouteReason)

/** MR-12: what the phone can tell about the photos of a message before anything is sent. */
enum class PhotoKind { MEAL, LABEL, UNKNOWN }

/** MR-12: which kinds of photo go to the fast model. A kind the phone cannot tell apart needs both. */
data class PhotoRouting(val mealOnFast: Boolean, val labelOnFast: Boolean) {
    fun onFast(kind: PhotoKind): Boolean = when (kind) {
        PhotoKind.MEAL -> mealOnFast
        PhotoKind.LABEL -> labelOnFast
        PhotoKind.UNKNOWN -> mealOnFast && labelOnFast
    }

    companion object {
        /** What the app ships. */
        val SHIPPED = PhotoRouting(ModelRouting.MEAL_PHOTOS_ON_FAST, ModelRouting.LABEL_PHOTOS_ON_FAST)
    }
}

/** MR-01..MR-08: the app picks the model and effort; the user does not. */
object ModelRouting {
    /** MR-10, MR-12: meal photos go to the fast model. Set to false to send them back to deep. */
    const val MEAL_PHOTOS_ON_FAST = true

    /** MR-10, MR-12: label photos, including one Claude asks for (LR-08). False sends them back to deep. */
    const val LABEL_PHOTOS_ON_FAST = true

    const val FAST_FALLBACK = "claude-haiku-5-5"
    const val DEEP_FALLBACK = "claude-sonnet-5-5"

    /** HA-03: model IDs are pinned in the app and never discovered at runtime. */
    fun model(tier: ModelTier): String =
        if (tier == ModelTier.FAST) FAST_FALLBACK else DEEP_FALLBACK

    /**
     * MR-03, MR-12, MR-13: everything goes fast except a photo of a kind that [photos] does not put on
     * fast. An escalation (MR-05) is a second fast try at high effort, known by its reason, not its tier.
     */
    fun chat(
        newPhotos: Boolean, escalation: Boolean = false, kind: PhotoKind = PhotoKind.UNKNOWN,
        photos: PhotoRouting = PhotoRouting.SHIPPED,
    ): Route = when {
        escalation -> route(ModelTier.FAST, RouteReason.ESCALATION, "high")
        newPhotos -> route(if (photos.onFast(kind)) ModelTier.FAST else ModelTier.DEEP, RouteReason.PHOTO)
        else -> route(ModelTier.FAST, RouteReason.TEXT)
    }

    /**
     * LR-08, MR-12: the label photo Claude asked for during a message on [current]. A message that has
     * already escalated stays on that route, so its one second try (MR-05, MR-13) is not lost or repeated.
     */
    fun requestedLabel(current: Route, photos: PhotoRouting = PhotoRouting.SHIPPED): Route =
        if (current.reason == RouteReason.ESCALATION) current
        else if (current.tier == ModelTier.DEEP) route(ModelTier.DEEP, RouteReason.PHOTO)
        else chat(newPhotos = true, kind = PhotoKind.LABEL, photos = photos)

    private fun route(tier: ModelTier, reason: RouteReason, effort: String = "medium") = Route(model(tier), effort, tier, reason)

    /** MR-06: chat titles on the fast tier at low effort. */
    fun title(): Route = Route(model(ModelTier.FAST), "low", ModelTier.FAST, RouteReason.TITLE)
}
