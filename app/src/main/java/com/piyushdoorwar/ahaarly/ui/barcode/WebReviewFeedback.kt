package com.piyushdoorwar.ahaarly.ui.barcode

internal enum class WebSaveChoice { LOCAL, SHARE }

internal data class WebReviewFeedback(
    val canShare: Boolean,
    val enabled: Boolean,
    val unavailable: String?,
    val progress: String?,
)

/** SC-07 / LK-24/26: local persistence precedes any catalog contribution. */
internal fun webReviewFeedback(
    settingsLoaded: Boolean, sharingEnabled: Boolean, signedIn: Boolean, eligible: Boolean,
    pending: WebSaveChoice?, busy: Boolean,
): WebReviewFeedback {
    val unavailable = when {
        !settingsLoaded -> "Checking sharing settings. You can still save locally."
        !sharingEnabled -> "Sharing is turned off in Settings. You can still save locally."
        !signedIn -> "Sign in to share products. You can still save locally."
        !eligible -> "This result is not eligible for sharing. You can still save locally."
        else -> null
    }
    val progress = when (pending) {
        WebSaveChoice.LOCAL -> "Saving on this device…"
        WebSaveChoice.SHARE -> "Saving on this device before requesting catalog review…"
        null -> if (busy) "Wait for the current action to finish." else null
    }
    return WebReviewFeedback(unavailable == null, !busy && pending == null, unavailable, progress)
}
