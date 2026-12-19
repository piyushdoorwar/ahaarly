package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

/** NB-01/NB-13: every screen uses the same fade-through, with no movement. */
internal object NavMotion {
    const val EXIT_MS = 90
    const val ENTER_MS = 150
    private val tabRoots = setOf("day", "dashboard", "food_log", "food_log/{date}", "meal_plan", "profile")

    fun isTabRoot(route: String?): Boolean = route in tabRoots
    fun isTabSwitch(from: String?, to: String?): Boolean = isTabRoot(from) && isTabRoot(to) && from != to

    fun enter(motion: Boolean): EnterTransition =
        if (motion) fadeIn(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(ENTER_MS, delay = EXIT_MS)) else EnterTransition.None

    fun exit(motion: Boolean): ExitTransition =
        if (motion) fadeOut(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.exit(EXIT_MS)) else ExitTransition.None
}

/** In-screen detail pages use the same fade as navigation destinations. */
@Composable
internal fun <T> ScreenFade(target: T, content: @Composable (T, Boolean) -> Unit) {
    val motion = appMotionEnabled()
    AnimatedContent(
        targetState = target,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { (NavMotion.enter(motion) togetherWith NavMotion.exit(motion)).using(null) },
        label = "Screen fade",
    ) { displayed ->
        val active = displayed == target
        val guard = if (active) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
        Box(Modifier.fillMaxSize().then(guard)) { content(displayed, active) }
    }
}
