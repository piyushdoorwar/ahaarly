package com.piyushdoorwar.ahaarly.ui.components

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalWindowInfo

/** A Material drawer shares its window with the page behind it; other modals own a window. */
internal val LocalBackgroundMotionBlocked = staticCompositionLocalOf { false }

internal fun motionPermitted(systemEnabled: Boolean, windowFocused: Boolean, backgroundBlocked: Boolean): Boolean =
    systemEnabled && windowFocused && !backgroundBlocked

@Composable
internal fun motionSurfaceFocused(): Boolean =
    LocalWindowInfo.current.isWindowFocused && !LocalBackgroundMotionBlocked.current

@Composable
internal fun appMotionEnabled(): Boolean =
    motionPermitted(ValueAnimator.areAnimatorsEnabled(), LocalWindowInfo.current.isWindowFocused,
        LocalBackgroundMotionBlocked.current)

@Composable
internal fun appMotionDuration(millis: Int): Int = if (appMotionEnabled()) millis else 0

/** LK-82: which transition a change uses. */
internal enum class TransitionKind { NONE, FADE, SHARED }

/**
 * LK-82: with system animations removed every change is instant; on low-RAM phones (and Android
 * below 12) shared-element and container transforms fall back to the plain fade, without blur.
 */
internal fun transitionKind(motion: Boolean, lowRam: Boolean, sdk: Int = android.os.Build.VERSION.SDK_INT): TransitionKind = when {
    !motion -> TransitionKind.NONE
    lowRam || sdk < android.os.Build.VERSION_CODES.S -> TransitionKind.FADE
    else -> TransitionKind.SHARED
}

@Composable
internal fun appTransitionKind(): TransitionKind {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lowRam = androidx.compose.runtime.remember(context) {
        (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
    }
    return transitionKind(appMotionEnabled(), lowRam)
}
