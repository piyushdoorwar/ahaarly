package com.piyushdoorwar.ahaarly.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.piyushdoorwar.ahaarly.core.look.viewfinderMaxHeight
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
private fun windowHeight(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

/** NV-17: a short window has no room to keep the page in view, so the sheet may fill it. */
@Composable
private fun captureLimit(): Dp = windowHeight() * if (LocalWindowShape.current.short) 1f else 0.68f

/** DC-10 / BC-02: Keep part of the composer or saved-food screen in view. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CaptureSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    val limit = captureLimit()
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = colors.surface,
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().modalEscape(onClose).heightIn(max = limit).verticalScroll(rememberScrollState()).padding(AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            DialogHeader(title, onClose)
            content()
        }
    }
}

@Composable
internal fun PhotoSelectionSheet(onClose: () -> Unit, onChoose: () -> Unit, single: Boolean = false) {
    val title = if (single) "Choose photo" else "Choose photos"
    CaptureSheet(title, onClose) {
        PrimaryButton(onChoose, Modifier.fillMaxWidth()) { Text(if (single) "Choose image" else "Choose images") }
    }
}

/** Only binds CameraX after access is granted and releases the viewfinder when the sheet leaves. */
@Composable
internal fun CameraCaptureSheet(
    title: String,
    useCases: Int,
    onClose: () -> Unit,
    fallback: @Composable () -> Unit,
    guide: @Composable BoxScope.() -> Unit = {},
    controls: @Composable (LifecycleCameraController, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    var allowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(allowed) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        asked = true
    }
    LaunchedEffect(Unit) {
        if (!allowed) permission.launch(Manifest.permission.CAMERA)
    }
    // Read here: inside the sheet the window is the sheet's own.
    val short = LocalWindowShape.current.short
    val finderHeight = viewfinderMaxHeight(windowHeight().value, captureLimit().value, short).dp
    CaptureSheet(title, onClose) {
        if (allowed) CameraViewfinder(useCases, finderHeight, short, guide, controls, fallback)
        else Text(if (asked) "Camera access is off." else "Allow camera access to continue.",
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
        if (!allowed) fallback()
    }
}

@Composable
private fun CameraViewfinder(
    useCases: Int, maxHeight: Dp, beside: Boolean, guide: @Composable BoxScope.() -> Unit,
    controls: @Composable (LifecycleCameraController, Boolean) -> Unit, fallback: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val colors = LocalAhaarlyColors.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val controller = remember(context, useCases) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(useCases)
        }
    }
    var ready by remember(controller) { mutableStateOf(false) }
    var unavailable by remember(controller) { mutableStateOf(false) }
    DisposableEffect(controller, lifecycle) {
        var active = true
        val initialization = controller.initializationFuture
        initialization.addListener({
            if (active) {
                unavailable = runCatching {
                    initialization.get()
                    check(controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                    controller.bindToLifecycle(lifecycle)
                }.isFailure
                ready = !unavailable
            }
        }, executor)
        onDispose {
            active = false
            controller.unbind()
        }
    }
    if (unavailable) {
        Text("The camera is unavailable.",
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning)
        fallback()
    } else ViewfinderLayout(maxHeight, beside, finder = {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.large)) {
            AndroidView(
                factory = { owner ->
                    PreviewView(owner).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
                },
                update = { preview -> preview.controller = controller },
                modifier = Modifier.fillMaxSize(),
            )
            guide()
        }
    }) {
        if (!ready) ActivityStatusLine("Starting camera…", ActivityStatus.RUNNING,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        controls(controller, ready)
        fallback()
    }
}

/**
 * NV-17: a 4:3 view above its controls, or beside them in a short window, so the shutter is always
 * in view. One layout places both, so turning the phone keeps the running camera.
 */
@Composable
private fun ViewfinderLayout(
    maxHeight: Dp, beside: Boolean, finder: @Composable () -> Unit, side: @Composable ColumnScope.() -> Unit,
) {
    Layout(content = {
        Box { finder() }
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), content = side)
    }, modifier = Modifier.fillMaxWidth()) { (view, controls), constraints ->
        val width = constraints.maxWidth
        val gap = AhaarlySpacing.s.roundToPx()
        val widest = if (beside) width * 11 / 20 else width
        val viewWidth = minOf(widest, maxHeight.roundToPx() * 4 / 3)
        val viewHeight = viewWidth * 3 / 4
        val placedView = view.measure(Constraints.fixed(viewWidth, viewHeight))
        val sideWidth = if (beside) (width - viewWidth - gap).coerceAtLeast(0) else width
        val placedControls = controls.measure(Constraints(minWidth = sideWidth, maxWidth = sideWidth))
        val height = if (beside) maxOf(viewHeight, placedControls.height) else viewHeight + gap + placedControls.height
        layout(width, height) {
            placedView.placeRelative(if (beside) 0 else (width - viewWidth) / 2, 0)
            if (beside) placedControls.placeRelative(viewWidth + gap, 0)
            else placedControls.placeRelative(0, viewHeight + gap)
        }
    }
}
