package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.camera.core.ExperimentalGetImage
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.ui.components.CameraCaptureSheet
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun BarcodeScannerSheet(onClose: () -> Unit, onManual: () -> Unit, onResult: (String) -> Unit) {
    val colors = LocalAhaarlyColors.current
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
        if (ready) BarcodeAnalysis(controller, onResult)
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun BarcodeAnalysis(controller: LifecycleCameraController, onResult: (String) -> Unit) {
    val context = LocalContext.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val latestResult by rememberUpdatedState(onResult)
    var unavailable by remember(controller) { mutableStateOf(false) }
    DisposableEffect(controller, executor) {
        var active = true
        var finished = false
        var pending = false
        val zoom = ZoomSuggestionOptions.Builder { ratio ->
            if (!active || finished) false
            else {
                controller.setZoomRatio(ratio)
                true
            }
        }.setMaxSupportedZoomRatio(controller.zoomState.value?.maxZoomRatio ?: 1f).build()
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_EAN_13, Barcode.FORMAT_ITF,
            ).setZoomSuggestionOptions(zoom).build(),
        )
        controller.setImageAnalysisAnalyzer(executor) { proxy ->
            val image = proxy.image
            if (image == null || !active || finished || pending) {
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
                                task.result.firstNotNullOfOrNull { barcode ->
                                    val raw = barcode.rawValue.orEmpty()
                                    if (barcode.format == Barcode.FORMAT_ITF && raw.length != 14) null
                                    else canonicalBarcode(raw)
                                }?.let { code ->
                                    finished = true
                                    latestResult(code)
                                }
                            } else {
                                finished = true
                                unavailable = true
                            }
                        }
                } catch (_: RuntimeException) {
                    proxy.close()
                    pending = false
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
    Text(
        if (unavailable) "The scanner is unavailable." else "Align the barcode in the frame.",
        color = if (unavailable) colors.warning else colors.muted,
    )
}
