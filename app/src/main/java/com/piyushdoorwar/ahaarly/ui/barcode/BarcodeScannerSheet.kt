package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.camera.core.ExperimentalGetImage
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.os.SystemClock
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeReadStability
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeScanWindow
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeZoomSmoother
import com.piyushdoorwar.ahaarly.data.catalog.catalogCode
import com.piyushdoorwar.ahaarly.ui.components.CameraCaptureSheet
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.delay

@Composable
internal fun BarcodeScannerSheet(onClose: () -> Unit, onManual: () -> Unit, onResult: (String) -> Unit) {
    val colors = LocalAhaarlyColors.current
    var attempt by remember { mutableIntStateOf(0) }
    var timedOut by remember { mutableStateOf(false) }
    CameraCaptureSheet(
        "Scan barcode", CameraController.IMAGE_ANALYSIS, onClose,
        fallback = { TextButton(onManual) { Text("Type barcode number") } },
        guide = {
            Box(
                Modifier.align(Alignment.Center).fillMaxWidth(0.72f).aspectRatio(2.8f)
                    .border(2.dp, colors.accent, MaterialTheme.shapes.medium),
            )
        },
    ) { controller, ready ->
        LaunchedEffect(controller, ready, attempt) {
            if (ready) {
                val window = BarcodeScanWindow(SystemClock.elapsedRealtime())
                delay(window.remaining(SystemClock.elapsedRealtime()))
                timedOut = window.expired(SystemClock.elapsedRealtime())
            }
        }
        if (ready && timedOut) {
            Column {
                Text("No stable barcode found in 30 seconds.", color = colors.warning)
                TextButton(onClick = { attempt++; timedOut = false }) { Text("Try scanning again") }
            }
        } else if (ready) {
            key(attempt) {
                BarcodeAnalysis(controller, onResult) { attempt++ }
            }
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun BarcodeAnalysis(controller: LifecycleCameraController, onResult: (String) -> Unit, onRetry: () -> Unit) {
    val context = LocalContext.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val latestResult by rememberUpdatedState(onResult)
    var unavailable by remember(controller) { mutableStateOf(false) }
    val retryNow by rememberUpdatedState(onRetry)
    DisposableEffect(controller, executor) {
        var active = true
        var finished = false
        var pending = false
        val stability = BarcodeReadStability()
        val zoomState = controller.zoomState.value
        val minZoom = zoomState?.minZoomRatio ?: 1f
        val maxZoom = (zoomState?.maxZoomRatio ?: 1f).coerceAtMost(2f).coerceAtLeast(minZoom)
        val zoomSmoother = BarcodeZoomSmoother(minZoom, maxZoom)
        val zoom = ZoomSuggestionOptions.Builder { ratio ->
            if (!active || finished) false
            else {
                val current = controller.zoomState.value?.zoomRatio ?: minZoom
                zoomSmoother.next(current, ratio, SystemClock.elapsedRealtime())?.let(controller::setZoomRatio)
                true
            }
        }.setMaxSupportedZoomRatio(maxZoom).build()
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_EAN_13, Barcode.FORMAT_ITF,
            ).setZoomSuggestionOptions(zoom).build(),
        )
        controller.setImageAnalysisAnalyzer(executor) { proxy ->
            val image = proxy.image
            if (image == null || !active || finished || pending) {
                if (image == null) stability.reset()
                proxy.close()
            } else {
                pending = true
                try {
                    scanner.process(InputImage.fromMediaImage(image, proxy.imageInfo.rotationDegrees))
                        .addOnCompleteListener(executor) { task ->
                            pending = false
                            proxy.close()
                            if (!active || finished) return@addOnCompleteListener
                            if (task.isSuccessful) {
                                stability.observe(task.result.map(::catalogCode))?.let { code ->
                                    finished = true
                                    latestResult(code)
                                }
                            } else {
                                stability.reset()
                                finished = true
                                unavailable = true
                            }
                        }
                } catch (_: RuntimeException) {
                    proxy.close()
                    pending = false
                    stability.reset()
                    finished = true
                    unavailable = true
                }
            }
        }
        onDispose {
            active = false
            controller.clearImageAnalysisAnalyzer()
            scanner.close()
        }
    }
    val colors = LocalAhaarlyColors.current
    if (unavailable) {
        Column {
            Text("The scanner is unavailable. Try again or type the barcode number.", color = colors.warning)
            TextButton(onClick = { retryNow() }) { Text("Try scanning again") }
        }
    } else Text("Align the barcode in the frame.", color = colors.muted)
}
