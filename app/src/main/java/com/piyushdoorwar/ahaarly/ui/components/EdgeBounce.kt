package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign

/**
 * LK-53: pulling past the start or end of a list moves it a little with resistance, and it
 * springs back on release; a fling that reaches an edge gives a small bump. Pure maths here so
 * the policy is tested on the JVM; [edgeBounce] wires it to nested scroll.
 */
internal object EdgeBouncePolicy {
    /** How far a drag can pull the content, as a share of [maxPx], never beyond it. */
    fun pull(offset: Float, delta: Float, maxPx: Float): Float {
        if (maxPx <= 0f || delta == 0f) return offset
        val resistance = (1f - abs(offset) / maxPx).coerceIn(0f, 1f) * 0.5f
        return (offset + delta * resistance).coerceIn(-maxPx, maxPx)
    }

    /** Dragging back toward the content undoes the pull before the list scrolls again. */
    fun release(offset: Float, delta: Float): Float = when {
        offset == 0f || delta == 0f || sign(offset) == sign(delta) -> offset
        abs(delta) >= abs(offset) -> 0f
        else -> offset + delta
    }

    /** Fling speed left at an edge, capped so the bump stays small. */
    fun bumpVelocity(available: Float, capPx: Float): Float = available.coerceIn(-capPx, capPx) * 0.6f
}

/**
 * Adds LK-53's edge bounce to a vertically scrolling list or column. Put it after any other
 * [nestedScroll] on the same list, and before `verticalScroll` on a column. With motion off
 * (system animations removed, or a background surface) the list keeps no edge effect.
 */
@Composable
fun Modifier.edgeBounce(): Modifier {
    if (!appMotionEnabled()) return this
    val density = LocalDensity.current
    val maxPx = with(density) { 96.dp.toPx() }
    val capPx = with(density) { 4000.dp.toPx() }
    val state = remember { EdgeBounceState() }
    val connection = remember(maxPx, capPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || state.offset == 0f) return Offset.Zero
                val before = state.offset
                state.offset = EdgeBouncePolicy.release(before, available.y)
                return Offset(0f, state.offset - before)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                state.offset = EdgeBouncePolicy.pull(state.offset, available.y, maxPx)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (state.offset == 0f) return Velocity.Zero
                settle(state, 0f)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (available.y == 0f || state.offset != 0f) return Velocity.Zero
                settle(state, EdgeBouncePolicy.bumpVelocity(available.y, capPx))
                return available
            }
        }
    }
    // Clip first, in the list's resting place: the moved list never draws over the header above it.
    return this.nestedScroll(connection).clipToBounds().graphicsLayer { translationY = state.offset }
}

private class EdgeBounceState {
    var offset by mutableFloatStateOf(0f)
}

private suspend fun settle(state: EdgeBounceState, velocity: Float) {
    animate(state.offset, 0f, velocity, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.spatial()) { value, _ ->
        state.offset = value
    }
}
