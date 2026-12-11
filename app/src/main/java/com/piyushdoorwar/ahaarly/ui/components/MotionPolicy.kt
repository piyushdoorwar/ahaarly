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
