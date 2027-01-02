package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.material3.TextButton
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import com.piyushdoorwar.ahaarly.ui.components.TransitionKind
import com.piyushdoorwar.ahaarly.ui.components.appTransitionKind
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * DC-16: full-screen photos with pinch and double-tap zoom, swiping between a message's photos.
 * LK-71: the viewer grows from the tapped thumbnail and shrinks back into it on close (300ms).
 * Dragging the photo down moves it with the finger and fades the backdrop; letting go past a
 * third of the screen closes it, otherwise it springs back. Low-RAM phones fade instead (LK-82).
 */
@Composable
fun PhotoViewer(files: List<File>, start: Int, origin: Rect? = null, onDelete: ((File) -> Unit)? = null, onDismiss: () -> Unit) {
    HoldsChat()
    val colors = LocalAhaarlyColors.current
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (files.size - 1).coerceAtLeast(0))) { files.size }
    var zoomed by remember { mutableStateOf(false) }
    val kind = appTransitionKind()
    val shown = remember { Animatable(if (kind == TransitionKind.NONE) 1f else 0f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(Unit) { if (shown.value < 1f) shown.animateTo(1f, AhaarlyMotion.enter(AhaarlyMotion.SHEET)) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            if (kind != TransitionKind.NONE) shown.animateTo(0f, AhaarlyMotion.exit(AhaarlyMotion.SHEET))
            onDismiss()
        }
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val height = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            Box(Modifier.fillMaxSize().graphicsLayer {
                alpha = shown.value * viewerBackdrop(drag.value, height)
            }.background(colors.scrim))
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val p = shown.value
                    val from = origin.takeIf { kind == TransitionKind.SHARED }
                    if (from != null) {
                        val scale = lerp(from.width / width, 1f, p)
                        scaleX = scale; scaleY = scale
                        translationX = lerp(from.center.x - width / 2f, 0f, p)
                        translationY = lerp(from.center.y - height / 2f, 0f, p) + drag.value
                    } else {
                        alpha = p
                        translationY = drag.value
                    }
                }.pointerInput(zoomed) {
                    if (zoomed) return@pointerInput
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (viewerDismisses(drag.value, height)) close()
                            else scope.launch { drag.animateTo(0f, AhaarlyMotion.spatial()) }
                        },
                        onDragCancel = { scope.launch { drag.animateTo(0f, AhaarlyMotion.spatial()) } },
                    ) { change, amount ->
                        change.consume()
                        scope.launch { drag.snapTo(drag.value + amount) }
                    }
                },
            ) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { files[it].path }) { page ->
                    ZoomableImage(files[page], onZoomChange = { if (page == pager.currentPage) zoomed = it })
                }
            }
            Box(Modifier.fillMaxSize().safeDrawingPadding().graphicsLayer { alpha = shown.value }) {
                IconButton(onClick = ::close, modifier = Modifier.align(Alignment.TopEnd).padding(AhaarlySpacing.s)) {
                    Icon(painterResource(AppIcons.close), "Close photo", Modifier.size(26.dp), tint = colors.onScrim)
                }
                // DC-18: for photos already sent; there is no Undo, since a deleted photo should be gone.
                if (onDelete != null) IconButton(onClick = { deleting = files.getOrNull(pager.currentPage) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(AhaarlySpacing.s).padding(end = 48.dp)) {
                    Icon(painterResource(AppIcons.delete), "Delete photo", Modifier.size(26.dp), tint = colors.onScrim)
                }
                if (files.size > 1) Text(
                    "${pager.currentPage + 1} of ${files.size}", Modifier.align(Alignment.TopCenter).padding(top = AhaarlySpacing.l),
                    color = colors.onScrim, style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        deleting?.let { file ->
            DeletePhotoQuestion(onDismiss = { deleting = null }) {
                deleting = null
                onDelete?.invoke(file)
                onDismiss()
            }
        }
    }
}

@Composable
private fun DeletePhotoQuestion(onDismiss: () -> Unit, onDelete: () -> Unit) = AskDialog(
    onDismissRequest = onDismiss, title = { Text("Delete this photo?") },
    text = { Text("It leaves this phone now. A copy in your Drive backup goes once older restore points are replaced. The message and the logged food stay.") },
    confirmButton = { TextButton(onClick = onDelete) { Text("Delete", color = LocalAhaarlyColors.current.danger) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
)

/** LK-71: the backdrop fades as the photo is dragged away. */
internal fun viewerBackdrop(drag: Float, height: Float): Float = (1f - kotlin.math.abs(drag) / height).coerceIn(0f, 1f)

/** LK-71: letting go past a third of the screen closes the viewer. */
internal fun viewerDismisses(drag: Float, height: Float): Boolean = kotlin.math.abs(drag) > height / 3f

private fun lerp(start: Float, stop: Float, fraction: Float) = start + (stop - start) * fraction

@Composable
private fun ZoomableImage(file: File, onZoomChange: (Boolean) -> Unit) {
    val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    fun apply(newScale: Float, newOffset: Offset) {
        scale = newScale.coerceIn(1f, 5f)
        offset = if (scale == 1f) Offset.Zero else newOffset
        onZoomChange(scale > 1f)
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(file) {
                detectTapGestures(onDoubleTap = { tap ->
                    if (scale > 1f) apply(1f, Offset.Zero)
                    else apply(2.5f, (Offset(size.width / 2f, size.height / 2f) - tap) * 1.5f)
                })
            }
            .pointerInput(file) {
                // Pinch always zooms; a one-finger drag pans only while zoomed, so the pager can swipe.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pinch = event.changes.count { it.pressed } > 1
                        if (pinch || scale > 1f) {
                            apply(scale * event.calculateZoom(), offset + event.calculatePan())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        image?.let {
            Image(
                it, "Food photo", Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                },
                contentScale = ContentScale.Fit,
            )
        }
    }
}
