package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import androidx.compose.runtime.mutableStateOf
import android.content.Context
import android.graphics.Rect as AndroidRect
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.theme.floatingShadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** UC-23: Defaults, the operator can change them. */
internal const val MESSAGE_MILLIS = 4_000
internal const val MESSAGE_ACTION_MILLIS = 5_000
/** FL-19: a removal that asked nothing first, and tells Health Connect when the time is over. */
internal const val MESSAGE_REMOVAL_MILLIS = 10_000

/**
 * UC-23: one passing message. [onEnd] runs once when its time is over or something replaces it, never after
 * its action. [screen] names the screen whose closing ends it early (FL-19); others outlive a screen change.
 */
internal class AppMessage(
    val text: String, val action: String? = null, val screen: String? = null,
    /** The row that shows the action itself (SK-20), so the bar stays away but the time still runs. */
    val inPlace: String? = null,
    val saved: SaveFeedbackEvent? = null,
    /** LK-73: a save offers View, except on My Foods itself. */
    val opensMyFoods: Boolean = false,
    private val millis: Int? = null,
    val onEnd: () -> Unit = {}, val onAction: () -> Unit = {},
) {
    val hasControl get() = action != null || opensMyFoods
    val baseMillis get() = millis ?: if (hasControl) MESSAGE_ACTION_MILLIS else MESSAGE_MILLIS
}

/** One at a time: a new message replaces the old one, whose wait is then over. */
internal class Messages {
    private val _current = MutableStateFlow<AppMessage?>(null)
    val current = _current.asStateFlow()

    fun show(message: AppMessage) {
        while (true) {
            val old = _current.value
            if (_current.compareAndSet(old, message)) { old?.onEnd?.invoke(); return }
        }
    }

    fun show(text: String) = show(AppMessage(text))

    /** False when the time was already over, so an action can never follow its own end. */
    fun act(message: AppMessage): Boolean = _current.compareAndSet(message, null).also { if (it) message.onAction() }

    fun end(message: AppMessage) { if (_current.compareAndSet(message, null)) message.onEnd() }

    /** Its screen closed, or with no name the app left the foreground. */
    fun endWait(screen: String? = null) {
        val message = _current.value ?: return
        if (message.screen != null && (screen == null || message.screen == screen)) end(message)
    }
}

internal val LocalMessages = staticCompositionLocalOf<Messages?> { null }

/** The top edges of composers and pinned actions on screen; the bar stays above the highest. */
private val LocalMessageAnchors = staticCompositionLocalOf<MutableMap<Any, Float>?> { null }

/** UC-23: marks a composer or a pinned action, so the bar sits 8dp above it. */
internal fun Modifier.keepsMessageAbove(): Modifier = composed {
    val anchors = LocalMessageAnchors.current
    val key = remember { Any() }
    DisposableEffect(anchors) { onDispose { anchors?.remove(key) } }
    onGloballyPositioned { anchors?.put(key, it.boundsInRoot().top) }
}

/** FL-19: the wait of a removal made on [screen] is over when the screen closes, but not when the phone turns. */
@Composable
internal fun EndsWait(screen: String, key: Any? = Unit) {
    val messages = LocalMessages.current
    val activity = androidx.activity.compose.LocalActivity.current
    DisposableEffect(messages, screen, key) { onDispose { if (activity?.isChangingConfigurations != true) messages?.endWait(screen) } }
}

/** Counts down only while [paused] is false. */
internal suspend fun runMessageTime(millis: Int, paused: () -> Boolean, now: () -> Long, tick: suspend (Long) -> Unit) {
    var left = millis.toLong()
    while (left > 0) {
        val before = now()
        tick(minOf(left, 100L))
        if (!paused()) left -= (now() - before).coerceAtLeast(1)
    }
}

/** The app's content with the one message bar above its bottom bar, composer or pinned action. */
@Composable
internal fun MessageHost(messages: Messages, modifier: Modifier = Modifier, onView: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val anchors = remember { mutableStateMapOf<Any, Float>() }
    var bottom by remember { mutableFloatStateOf(0f) }
    androidx.compose.runtime.CompositionLocalProvider(LocalMessages provides messages, LocalMessageAnchors provides anchors) {
        Box(modifier.onGloballyPositioned { bottom = it.boundsInRoot().bottom }) {
            content()
            val message by messages.current.collectAsStateWithLifecycle()
            message?.let { MessageTimer(messages, it) }
            // LK-104: it rises from 16dp below and leaves faster; the last message stays drawn while it leaves.
            val showing = message?.takeIf { it.inPlace == null }
            var drawn by remember { mutableStateOf(showing) }
            if (showing != null) drawn = showing
            val rise = with(LocalDensity.current) { AhaarlySpacing.l.roundToPx() }
            val motion = appMotionEnabled()
            AnimatedVisibility(showing != null, Modifier.align(Alignment.BottomCenter),
                enter = if (motion) slideInVertically(AhaarlyMotion.enter(AhaarlyMotion.CARD)) { rise } + fadeIn(AhaarlyMotion.enter(AhaarlyMotion.CARD)) else EnterTransition.None,
                exit = if (motion) slideOutVertically(AhaarlyMotion.exit(AhaarlyMotion.QUICK)) { rise } + fadeOut(AhaarlyMotion.exit(AhaarlyMotion.QUICK)) else ExitTransition.None,
            ) {
                val shown = drawn ?: return@AnimatedVisibility
                val above = anchors.values.filter { it > 0f && it < bottom }.minOrNull()?.let { bottom - it } ?: 0f
                MessageBar(shown, { messages.act(shown) }, onView, Modifier
                    .then(if (above == 0f) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier)
                    .padding(bottom = with(LocalDensity.current) { above.toDp() } + AhaarlySpacing.s)
                    .padding(horizontal = AhaarlySpacing.l))
            }
        }
    }
}

/** UC-23: an open sheet or dialog covers the bar, so it shows the message inside itself. The host keeps the time. */
@Composable
internal fun MessageInSheet(modifier: Modifier = Modifier) {
    val messages = LocalMessages.current ?: return
    val message by messages.current.collectAsStateWithLifecycle()
    message?.takeIf { it.inPlace == null }?.let { shown -> MessageBar(shown, { messages.act(shown) }, null, modifier.padding(horizontal = AhaarlySpacing.l)) }
}

private val barBounds = AndroidRect()

@Composable
private fun MessageTimer(messages: Messages, message: AppMessage) {
    val view = LocalView.current
    LaunchedEffect(message) {
        val manager = view.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val content = AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_ICONS or
            if (message.hasControl) AccessibilityManager.FLAG_CONTENT_CONTROLS else 0
        runMessageTime(manager.getRecommendedTimeoutMillis(message.baseMillis, content),
            paused = { manager.isTouchExplorationEnabled && view.accessibilityFocusInside(barBounds) },
            now = SystemClock::uptimeMillis) { delay(it) }
        messages.end(message)
    }
}

/** TalkBack's focus is a rectangle on the screen; it pauses the time while it is on the bar. */
private fun View.accessibilityFocusInside(area: AndroidRect): Boolean {
    val node = accessibilityNodeProvider?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY) ?: return false
    val focus = AndroidRect().also(node::getBoundsInScreen)
    return !area.isEmpty && area.contains(focus.centerX(), focus.centerY())
}

@Composable
private fun MessageBar(message: AppMessage, onAction: () -> Unit, onView: (() -> Unit)?, modifier: Modifier) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.medium
    val view = LocalView.current
    DisposableEffect(message) { onDispose { barBounds.setEmpty() } }
    Row(modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().onGloballyPositioned {
        val place = IntArray(2).also(view::getLocationOnScreen)
        val box = it.boundsInRoot()
        barBounds.set(box.left.toInt() + place[0], box.top.toInt() + place[1], box.right.toInt() + place[0], box.bottom.toInt() + place[1])
    }.floatingShadow(shape).background(colors.surface, shape).heightIn(min = 48.dp)
        .padding(start = AhaarlySpacing.l, end = AhaarlySpacing.s),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        if (message.saved != null) SaveConfirmationRow(message.text, message.saved, Modifier.weight(1f).padding(vertical = AhaarlySpacing.m))
        else SwapInPlace(message.text, Modifier.weight(1f).padding(vertical = AhaarlySpacing.m).semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(it, color = colors.ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (message.opensMyFoods && onView != null) TextButton({ onAction(); onView() }, Modifier.heightIn(min = 48.dp)) { Text("View") }
        message.action?.let { TextButton(onAction, Modifier.heightIn(min = 48.dp)) { Text(it) } }
    }
}
