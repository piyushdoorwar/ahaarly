package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import com.piyushdoorwar.ahaarly.ui.update.UpdateRequiredNotice
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import kotlinx.coroutines.CancellationException

internal data class BarcodeMatch(
    val food: MyFood,
    val savedId: String? = null,
    val fromCatalog: Boolean = false,
    val stale: Boolean = false,
    val editManually: Boolean = false,
)

internal fun BarcodeMatch.catalogNote(): String? = if (!fromCatalog) null else {
    "Source: Open Food Facts (ODbL)." + if (stale) " Showing cached catalog figures." else ""
}

@Composable
internal fun BarcodeLookup(
    updates: UpdateViewModel,
    onDismiss: () -> Unit,
    onMatch: (BarcodeMatch) -> Unit,
    onCamera: (String?) -> Unit,
    onUnauthorized: (Int, String) -> Unit,
    recheck: FoodReference? = null,
) {
    val context = LocalContext.current
    val app = context.applicationContext as AhaarlyApp
    val updateRequired by updates.required.collectAsStateWithLifecycle()
    val latestMatch by rememberUpdatedState(onMatch)
    val latestUnauthorized by rememberUpdatedState(onUnauthorized)
    var input by remember { mutableStateOf(recheck?.food?.barcode.orEmpty()) }
    var request by remember { mutableStateOf(recheck?.food?.barcode) }
    var error by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(recheck == null) }
    var fromCameraScan by remember { mutableStateOf(false) }
    val code = canonicalBarcode(input)

    LaunchedEffect(request) {
        val barcode = request ?: return@LaunchedEffect
        val viaScan = fromCameraScan
        fromCameraScan = false
        error = null
        missing = false
        unavailable = false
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
                unavailable = true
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
                    e.statusCode == BackendAuthClient.UPDATE_REQUIRED -> {
                        if (recheck == null) error = "This barcode isn't saved in My Foods."
                    }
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
                        unavailable = true
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            app.container.telemetry.recordFeature("barcode_lookup", "barcode", detail = "lookup_error")
            app.container.telemetry.recordError("backend_error", "barcode", e)
            error = "Barcode lookup is temporarily unavailable."
            unavailable = true
        } finally {
            request = null
        }
    }

    if (scanning) {
        BarcodeScannerSheet(
            onClose = onDismiss,
            onManual = { scanning = false },
            onResult = { scanned ->
                scanning = false
                input = scanned
                fromCameraScan = true
                request = scanned
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when {
            request != null -> "Looking up barcode…"
            recheck != null -> "Recheck catalog"
            else -> "Type barcode number"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (request != null) {
                    LinearProgressIndicator()
                } else {
                    updateRequired?.let {
                        UpdateRequiredNotice(updates, it, "Update Ahaarly to use the online barcode catalog.")
                    }
                    if (updateRequired == null || recheck == null) {
                        OutlinedTextField(
                            input, { input = it; error = null; missing = false; unavailable = false },
                            label = { Text("Barcode number") }, singleLine = true, readOnly = recheck != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = input.isNotBlank() && code == null,
                            supportingText = if (input.isNotBlank() && code == null) {
                                { Text("Enter a valid 8, 12, 13 or 14 digit barcode.") }
                            } else null,
                        )
                    }
                    error?.let { Text(it) }
                    val updateBlocked = updateRequired != null
                    if (missing && !updateBlocked) Text("This barcode isn't in the catalog yet.")
                    if (recheck == null && (missing || updateBlocked) && code != null) {
                        TextButton(onClick = { onCamera(code) }) { Text("Photograph label with AI") }
                    }
                    if (code != null && (unavailable || (missing || updateBlocked) && recheck == null)) {
                        TextButton(onClick = {
                            val food = recheck?.food ?: MyFood(barcode = code)
                            latestMatch(BarcodeMatch(food, recheck?.id, editManually = true))
                        }) { Text("Enter manually") }
                    }
                    if (!missing && recheck == null) {
                        TextButton(onClick = { error = null; unavailable = false; scanning = true }) { Text("Scan barcode") }
                    }
                }
            }
        },
        confirmButton = {
            if (request == null && !missing && (updateRequired == null || recheck == null)) {
                TextButton(enabled = code != null, onClick = { request = code }) {
                    Text(when {
                        updateRequired != null -> "Look up saved food"
                        error != null -> "Try again"
                        else -> "Look up"
                    })
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
