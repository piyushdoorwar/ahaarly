package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import kotlinx.coroutines.CancellationException

internal data class BarcodeMatch(val food: MyFood, val savedId: String? = null, val fromCatalog: Boolean = false, val stale: Boolean = false)

internal fun BarcodeMatch.catalogNote(): String? = if (!fromCatalog) null else {
    "Source: Open Food Facts (ODbL)." + if (stale) " Showing cached catalog figures." else ""
}

@Composable
internal fun BarcodeLookup(
    onDismiss: () -> Unit,
    onMatch: (BarcodeMatch) -> Unit,
    onCamera: (String?) -> Unit,
    onUnauthorized: (Int, String) -> Unit,
    recheck: FoodReference? = null,
) {
    val context = LocalContext.current
    val app = context.applicationContext as AhaarlyApp
    val latestMatch by rememberUpdatedState(onMatch)
    val latestUnauthorized by rememberUpdatedState(onUnauthorized)
    var input by remember { mutableStateOf(recheck?.food?.barcode.orEmpty()) }
    var request by remember { mutableStateOf(recheck?.food?.barcode) }
    var error by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var fromCameraScan by remember { mutableStateOf(false) }
    val code = canonicalBarcode(input)

    LaunchedEffect(request) {
        val barcode = request ?: return@LaunchedEffect
        val viaScan = fromCameraScan
        fromCameraScan = false
        error = null
        missing = false
        try {
            if (recheck == null) {
                val saved = MyFoodRepository(app.container.database).findByBarcode(barcode)
                if (saved != null) {
                    app.container.telemetry.recordFeature(
                        "barcode_lookup", "barcode", detail = if (viaScan) "scan_hit" else "manual_hit",
                    )
                    latestMatch(BarcodeMatch(saved.food, saved.id))
                    return@LaunchedEffect
                }
            }
            val session = app.container.sessions.useSaved()
            if (session == null) {
                error = "Sign in again to use the online catalog."
                return@LaunchedEffect
            }
            try {
                val result = app.container.authClient.lookupBarcode(barcode, session)
                app.container.telemetry.recordFeature(
                    "barcode_lookup", "barcode", detail = if (viaScan) "scan_hit" else "manual_hit",
                )
                latestMatch(BarcodeMatch(result.asFood(), recheck?.id, fromCatalog = true, stale = result.stale))
            } catch (e: BackendAuthClient.AuthHttpException) {
                when {
                    AuthPolicy.isAuthoritativeSignOutStatus(e.statusCode) -> latestUnauthorized(e.statusCode, session)
                    e.statusCode == 404 && e.errorCode == "product_not_found" -> {
                        app.container.telemetry.recordFeature(
                            "barcode_lookup", "barcode", detail = if (viaScan) "scan_miss" else "manual_miss",
                        )
                        missing = true
                    }
                    else -> {
                        app.container.telemetry.recordFeature("barcode_lookup", "barcode", detail = "lookup_error")
                        app.container.telemetry.recordError("backend_error", "barcode", e, httpStatus = e.statusCode)
                        error = "Barcode lookup is temporarily unavailable."
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            app.container.telemetry.recordFeature("barcode_lookup", "barcode", detail = "lookup_error")
            app.container.telemetry.recordError("backend_error", "barcode", e)
            error = "Barcode lookup is temporarily unavailable."
        } finally {
            request = null
        }
    }

    fun scan() {
        error = null
        missing = false
        scanning = true
        val task = try {
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_EAN_13, Barcode.FORMAT_ITF,
            ).enableAutoZoom().build()
            GmsBarcodeScanning.getClient(context, options).startScan()
        } catch (_: RuntimeException) {
            scanning = false
            error = "The scanner is unavailable. Type the number below."
            return
        }
        task
            .addOnSuccessListener { result ->
                input = result.rawValue.orEmpty()
                val isRetailFormat = result.format != Barcode.FORMAT_ITF || input.length == 14
                val canonical = if (isRetailFormat) canonicalBarcode(input) else null
                fromCameraScan = canonical != null
                request = canonical
                if (request == null) error = "Couldn't read a valid retail barcode. Type the number below."
            }
            .addOnFailureListener { error = "The scanner is unavailable. Type the number below." }
            .addOnCompleteListener { scanning = false }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (request != null) "Looking up barcode…" else "Type or scan a barcode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (request != null) {
                    LinearProgressIndicator()
                } else {
                    OutlinedTextField(
                        input, { input = it; error = null; missing = false },
                        label = { Text("Barcode number") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = input.isNotBlank() && code == null,
                        supportingText = if (input.isNotBlank() && code == null) {
                            { Text("Enter a valid 8, 12, 13 or 14 digit barcode.") }
                        } else null,
                    )
                    error?.let { Text(it) }
                    if (missing) {
                        Text("This barcode isn't in the catalog yet.")
                        TextButton(onClick = { onCamera(code) }) { Text("Photograph label with AI") }
                        TextButton(onClick = {
                            latestMatch(BarcodeMatch(MyFood(barcode = code), recheck?.id))
                        }) { Text("Enter manually") }
                    } else {
                        TextButton(enabled = !scanning, onClick = ::scan) { Text("Scan barcode") }
                    }
                }
            }
        },
        confirmButton = {
            if (request == null && !missing) {
                TextButton(enabled = code != null && !scanning, onClick = { request = code }) {
                    Text(if (error == null) "Look up" else "Try again")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
