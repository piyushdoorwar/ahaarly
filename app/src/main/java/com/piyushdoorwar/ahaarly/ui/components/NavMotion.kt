package com.piyushdoorwar.ahaarly.ui.components

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.navigation.NavBackStackEntry

/**
 * NB-01 / NB-13: one motion for every route change, set once on the NavHost. Pages slide
 * horizontally (deeper comes in from the end edge, back reverses it) and tabs fade through.
 * Nothing is scaled or shrunk toward the centre, including the predictive back gesture, which
 * would otherwise fall back to the library's scale-down default.
 */
internal object NavMotion {
    private const val SLIDE_MS = 300
    private const val PARALLAX = 4 // the page underneath moves a quarter of its width

    /** The root route of each tab; a change between two of them is a tab switch, not a step. */
    private val tabRoots = setOf("day", "dashboard", "food_log", "food_log/{date}", "meal_plan", "profile")

    fun isTabRoot(route: String?): Boolean = route in tabRoots
    fun isTabSwitch(from: String?, to: String?): Boolean = isTabRoot(from) && isTabRoot(to) && from != to

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabSwitch() =
        isTabSwitch(initialState.destination.route, targetState.destination.route)

    fun enter(scope: AnimatedContentTransitionScope<NavBackStackEntry>, motion: Boolean): EnterTransition = when {
        !motion -> EnterTransition.None
        scope.tabSwitch() -> fadeIn(tween(150, delayMillis = 90))
        else -> scope.slideIntoContainer(SlideDirection.Start, tween(SLIDE_MS, easing = FastOutSlowInEasing)) { it }
    }

    fun exit(scope: AnimatedContentTransitionScope<NavBackStackEntry>, motion: Boolean): ExitTransition = when {
        !motion -> ExitTransition.None
        scope.tabSwitch() -> fadeOut(tween(90))
        else -> scope.slideOutOfContainer(SlideDirection.Start, tween(SLIDE_MS, easing = FastOutSlowInEasing)) { it / PARALLAX } +
            fadeOut(tween(SLIDE_MS), targetAlpha = 0.7f)
    }

    fun popEnter(scope: AnimatedContentTransitionScope<NavBackStackEntry>, motion: Boolean,
        edge: Int = BackEventCompat.EDGE_LEFT): EnterTransition = when {
        !motion -> EnterTransition.None
        scope.tabSwitch() -> fadeIn(tween(150, delayMillis = 90))
        else -> scope.slideIntoContainer(towards(edge), tween(SLIDE_MS, easing = FastOutSlowInEasing)) { it / PARALLAX } +
            fadeIn(tween(SLIDE_MS), initialAlpha = 0.7f)
    }

    fun popExit(scope: AnimatedContentTransitionScope<NavBackStackEntry>, motion: Boolean,
        edge: Int = BackEventCompat.EDGE_LEFT): ExitTransition = when {
        !motion -> ExitTransition.None
        scope.tabSwitch() -> fadeOut(tween(90))
        else -> scope.slideOutOfContainer(towards(edge), tween(SLIDE_MS, easing = FastOutSlowInEasing)) { it }
    }

    /** A gesture from the left edge sends the page toward the end; from the right edge, toward the start. */
    private fun towards(edge: Int) = if (edge == BackEventCompat.EDGE_RIGHT) SlideDirection.Start else SlideDirection.End
}
