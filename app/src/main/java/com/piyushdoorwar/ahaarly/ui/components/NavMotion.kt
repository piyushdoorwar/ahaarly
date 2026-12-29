package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion

/**
 * NB-01 as revised by LK-74..76: one fade through for tabs and every page change (70ms out, 130ms
 * in, the incoming page scaling from 0.98), the shared X axis for Profile and Settings subpages
 * (250ms, forward to the right), and rows that grow into their in-screen page (LK-75).
 */
internal object NavMotion {
    const val EXIT_MS = 70
    const val ENTER_MS = 130
    const val AXIS_MS = AhaarlyMotion.CARD
    /** About 30dp on a 400dp-wide phone, as Material's shared axis moves. */
    const val AXIS_SHIFT = 0.075f
    private val tabRoots = setOf("day", "dashboard", "food_log", "food_log/{date}", "meal_plan", "profile")
    /** LK-76: Profile, Settings and the pages they open, by depth. */
    private val axisDepth = mapOf(
        "profile" to 0, "settings" to 1,
        "credits" to 2, "backup" to 2, "erase_data" to 2, "health_connect" to 2, "permissions" to 2, "usage" to 2, "voucher_redemption" to 3, "buy_credits" to 3, "profile_targets" to 3,
    )

    fun isTabRoot(route: String?): Boolean = route in tabRoots
    fun isTabSwitch(from: String?, to: String?): Boolean = isTabRoot(from) && isTabRoot(to) && from != to

    /** LK-76: +1 forward (deeper, enters from the right), -1 back, null when the pair is not on the axis. */
    fun axis(from: String?, to: String?): Int? {
        val a = axisDepth[from] ?: return null
        val b = axisDepth[to] ?: return null
        return if (b > a) 1 else if (b < a) -1 else null
    }

    fun enter(motion: Boolean, from: String? = null, to: String? = null): EnterTransition {
        if (!motion) return EnterTransition.None
        val direction = axis(from, to)
        return if (direction != null) axisEnter(direction) else
            fadeIn(AhaarlyMotion.enter(ENTER_MS, delay = EXIT_MS)) +
                scaleIn(AhaarlyMotion.enter(ENTER_MS, delay = EXIT_MS), initialScale = AhaarlyMotion.TAB_SCALE)
    }

    fun exit(motion: Boolean, from: String? = null, to: String? = null): ExitTransition {
        if (!motion) return ExitTransition.None
        val direction = axis(from, to)
        return if (direction != null) axisExit(direction) else fadeOut(AhaarlyMotion.exit(EXIT_MS))
    }

    fun axisEnter(direction: Int): EnterTransition =
        slideInHorizontally(AhaarlyMotion.enter(AXIS_MS)) { (it * AXIS_SHIFT * direction).toInt() } +
            fadeIn(AhaarlyMotion.enter(AXIS_MS))

    fun axisExit(direction: Int): ExitTransition =
        slideOutHorizontally(AhaarlyMotion.exit(AXIS_MS)) { (-it * AXIS_SHIFT * direction).toInt() } +
            fadeOut(AhaarlyMotion.exit(AXIS_MS))
}

/** LK-75: the scopes a row needs to grow into its page; null outside a [ScreenFade]. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal class PageGrowScope(val shared: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

internal val LocalPageGrow = compositionLocalOf<PageGrowScope?> { null }

/**
 * LK-75: a row and the page it opens share [key]; the row's bounds grow into the page (350ms) and
 * shrink back on Back. Plain fade when motion is off, on low-RAM phones, or outside a [ScreenFade].
 */
@OptIn(ExperimentalSharedTransitionApi::class)
internal fun Modifier.growsIntoPage(key: String): Modifier = composed {
    val scope = LocalPageGrow.current
    if (scope == null || appTransitionKind() != TransitionKind.SHARED) return@composed this
    with(scope.shared) {
        this@composed.sharedBounds(
            rememberSharedContentState(key), scope.visibility,
            boundsTransform = BoundsTransform { _, _ -> AhaarlyMotion.inPlace(AhaarlyMotion.TRANSFORM) },
        )
    }
}

/**
 * In-screen detail pages use the same fade through as navigation destinations. Rows and pages
 * marked with [growsIntoPage] grow between each other (LK-75). With [axis], the change runs on
 * the shared X axis instead (LK-76): it returns +1 to go deeper, -1 to come back.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun <T> ScreenFade(target: T, axis: ((T, T) -> Int?)? = null, content: @Composable (T, Boolean) -> Unit) {
    val motion = appMotionEnabled()
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        val shared = this
        AnimatedContent(
            targetState = target,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val direction = if (motion) axis?.invoke(initialState, targetState) else null
                if (direction != null) (NavMotion.axisEnter(direction) togetherWith NavMotion.axisExit(direction)).using(null)
                else (NavMotion.enter(motion) togetherWith NavMotion.exit(motion)).using(null)
            },
            label = "Screen fade",
        ) { displayed ->
            val active = displayed == target
            val guard = if (active) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
            CompositionLocalProvider(LocalPageGrow provides PageGrowScope(shared, this)) {
                Box(Modifier.fillMaxSize().then(guard)) { content(displayed, active) }
            }
        }
    }
}

/** LK-76: a step change that moves on the shared X axis, forward to the right (setup steps). */
@Composable
internal fun <T> AxisContent(target: T, direction: (T, T) -> Int?, content: @Composable (T) -> Unit) {
    val motion = appMotionEnabled()
    AnimatedContent(
        targetState = target,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val d = if (motion) direction(initialState, targetState) else null
            if (d == null) (EnterTransition.None togetherWith ExitTransition.None).using(null)
            else (NavMotion.axisEnter(d) togetherWith NavMotion.axisExit(d)).using(null)
        },
        label = "Shared axis",
    ) { displayed -> content(displayed) }
}
