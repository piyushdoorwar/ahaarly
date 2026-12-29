package com.piyushdoorwar.ahaarly.ui.auth

import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy

/** GA-13: the question and its request. It says "signed out" only after the server did it. */
data class SignOutEverywhereFeedback(
    val dialogOpen: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
) {
    fun open() = if (dialogOpen) this else SignOutEverywhereFeedback(dialogOpen = true)
    fun dismiss() = if (busy) this else SignOutEverywhereFeedback()
    fun start() = if (!dialogOpen || busy) this else copy(busy = true, error = null)
    fun fail(tooMany: String? = null) = if (!busy) this else copy(busy = false,
        error = tooMany ?: "Couldn't sign out your phones. Check your connection and try again.")

    companion object {
        /** A refused session is one that is already signed out, so this phone leaves too. */
        fun signsOutHere(status: Int): Boolean = AuthPolicy.isAuthoritativeSignOutStatus(status)
    }
}
