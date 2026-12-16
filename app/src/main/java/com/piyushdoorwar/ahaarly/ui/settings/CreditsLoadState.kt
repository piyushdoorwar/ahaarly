package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary

data class CreditsLoadState(
    val loading: Boolean = false,
    val summary: CreditsSummary? = null,
    val error: String? = null,
) {
    fun refreshing(): CreditsLoadState = copy(loading = true, error = null)

    fun loaded(summary: CreditsSummary): CreditsLoadState =
        CreditsLoadState(summary = summary)

    fun failed(message: String): CreditsLoadState =
        copy(loading = false, error = message)
}

internal fun creditsLoadError(statusCode: Int?): String =
    if (statusCode == 401 || statusCode == 403) {
        "Sign in again to view credits."
    } else {
        "Couldn't load credits. Check your connection and retry."
    }
