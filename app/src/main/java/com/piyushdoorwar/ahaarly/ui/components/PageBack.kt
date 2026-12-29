package com.piyushdoorwar.ahaarly.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

/**
 * NB-02, NB-03: the system back of a page that handles it itself. The page's arrow gets the same [onBack].
 * It commits only when the gesture is finished; a cancelled gesture changes nothing.
 */
@Composable
internal fun PageBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val commit by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled) { progress ->
        progress.collect { }
        commit()
    }
}

/**
 * NB-06: while [busy] the arrow and the system back both stay on the page and say why. Returns the
 * page's one handler, for the arrow.
 */
@Composable
internal fun busyAwareBack(busy: Boolean, reason: String, onBack: () -> Unit): () -> Unit {
    val messages = LocalMessages.current
    PageBackHandler(busy) { messages?.show(reason) }
    return { if (busy) messages?.show(reason) else onBack() }
}

internal const val WAIT_FOR_BACKUP = "Wait for the backup to finish"
internal const val WAIT_FOR_PURCHASE = "Wait for the purchase to finish"
internal const val WAIT_FOR_VOUCHER = "Wait for the voucher to be redeemed"
internal const val WAIT_FOR_SAVE = "Wait for the save to finish"
internal const val WAIT_FOR_REPLY = "Wait for the reply to finish"

/** NB-10: which control opened the page above this one, so focus goes back to it on return. */
internal class PageReturn(opener: String? = null) { var opener by mutableStateOf(opener) }

internal val LocalPageReturn = compositionLocalOf<PageReturn?> { null }

@Composable
internal fun rememberPageReturn(): PageReturn = rememberSaveable(
    saver = Saver<PageReturn, String>({ it.opener.orEmpty() }, { PageReturn(it.ifEmpty { null }) })) { PageReturn() }

/** NB-10: the opener named [key] takes focus once, when its page is shown again. */
@Composable
internal fun Modifier.takesFocusBack(key: String, page: PageReturn? = LocalPageReturn.current): Modifier {
    if (page == null) return this
    val focus = remember { FocusRequester() }
    LaunchedEffect(page) {
        if (page.opener != key) return@LaunchedEffect
        page.opener = null
        withFrameNanos { }
        // The row can be gone or disabled by now; the page's title is announced either way.
        runCatching { focus.requestFocus() }
    }
    return focusRequester(focus)
}
