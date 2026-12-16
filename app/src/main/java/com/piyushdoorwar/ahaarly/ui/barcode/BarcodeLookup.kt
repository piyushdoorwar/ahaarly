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
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.barcode.parsePackMeasure
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import com.piyushdoorwar.ahaarly.ui.update.UpdateRequiredNotice
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.claude.claudeFailure
import com.piyushdoorwar.ahaarly.data.db.recordUsage
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.barcode.MissAction
import com.piyushdoorwar.ahaarly.core.barcode.missActions

internal data class BarcodeMatch(
    val food: MyFood,
    val savedId: String? = null,
    val fromCatalog: Boolean = false,
    val catalogVersion: Int? = null,
    val editManually: Boolean = false,
    val webResult: Boolean = false,
    val printedServing: Double? = null,
    val nutritionInsights: com.piyushdoorwar.ahaarly.core.insight.InsightV2Result? = null,
)

internal fun BarcodeMatch.catalogNote(): String? = catalogVersion?.let { "Ahaarly catalog · Version $it" }
    ?: if (food.source == MyFoodSource.WEB_SEARCH) "Web result · Check the source and all values before saving." else null

@Composable
internal fun BarcodeLookup(
    updates: UpdateViewModel,
    onDismiss: () -> Unit,
    onMatch: (BarcodeMatch) -> Unit,
    onCamera: (String?) -> Unit,
    onUnauthorized: (Int, String) -> Unit,
    recheck: FoodReference? = null,
    onSeedMiss: ((String) -> Unit)? = null,
    onLabelCapture: ((String, Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.applicationContext as AhaarlyApp
    val updateRequired by updates.required.collectAsStateWithLifecycle()
    val latestMatch by rememberUpdatedState(onMatch)
    val latestUnauthorized by rememberUpdatedState(onUnauthorized)
    val latestSeedMiss by rememberUpdatedState(onSeedMiss)
    var input by remember { mutableStateOf(recheck?.food?.barcode.orEmpty()) }
    var request by remember { mutableStateOf(recheck?.food?.barcode) }
    var error by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(recheck == null) }
    var fromCameraScan by remember { mutableStateOf(false) }
    val code = canonicalBarcode(input)
    val entryIssue = barcodeEntryIssue(input)
    var confirmSearch by remember { mutableStateOf(false) }
    var returnToSearch by remember { mutableStateOf(false) }
    var searchRequest by remember { mutableStateOf<String?>(null) }
    val searching = searchRequest != null
    LaunchedEffect(searchRequest) {
        val barcode = searchRequest ?: return@LaunchedEffect
        try {
            val session = app.container.sessions.useSaved()
            if (session == null) { error = "Sign in again to search the web."; return@LaunchedEffect }
            val route = ModelRouting.chat(newPhotos = false)
            val food = app.container.claude.searchBarcode(session, route, barcode,
                app.container.database.dayDao().recordUsage("barcode_web_search", route))
            if (food == null) error = "No matching cited product with complete nutrition was found. Photograph the label or enter details manually."
            else latestMatch(BarcodeMatch(food, webResult = true))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val failure = claudeFailure(e)
            if (ReplyFailure.needsCredits(failure.reason)) app.container.requestInsufficientCreditsPrompt()
            error = if (ReplyFailure.needsCredits(failure.reason)) ReplyFailure.message(failure.reason)
                else "Web search could not complete. Try again, photograph the label or enter details manually."
        } finally {
            app.container.requestCreditsRefresh()
            searchRequest = null
        }
    }

    LaunchedEffect(request) {
        val barcode = request ?: return@LaunchedEffect
        val viaScan = fromCameraScan
        fromCameraScan = false
        error = null
        missing = false
        unavailable = false
        try {
            if (recheck == null && latestSeedMiss == null) {
                val saved = MyFoodRepository(app.container.database).findByBarcode(barcode)
                if (saved != null) {
                    app.container.telemetry.recordFeature(
                        "barcode_lookup", "barcode", detail = if (viaScan) "scan_hit" else "manual_hit",
                    )
                    app.container.reportLocalCatalogMatch()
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
                latestMatch(BarcodeMatch(result.asFood(), recheck?.id, fromCatalog = true, catalogVersion = result.version,
                    printedServing = result.product.servingSize?.let(::parsePackMeasure)
                        ?.takeIf { it.basis.unit == result.product.basis }?.amount,
                    nutritionInsights = result.nutritionInsights()))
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
                        if (latestSeedMiss == null) missing = true
                        else latestSeedMiss?.invoke(barcode)
                    }
                    e.statusCode == 429 -> {
                        error = e.retryMessage()
                        unavailable = true
                    }
                    else -> {
                        app.container.telemetry.recordFeature("barcode_lookup", "barcode", detail = "lookup_error")
                        app.container.telemetry.recordError("backend_error", "barcode", e, httpStatus = e.statusCode)
                        error = "The Ahaarly catalog could not be reached."
                        unavailable = true
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            app.container.telemetry.recordFeature("barcode_lookup", "barcode", detail = "lookup_error")
            app.container.telemetry.recordError("backend_error", "barcode", e)
            error = "The Ahaarly catalog could not be reached."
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

    if (confirmSearch) {
        AlertDialog(onDismissRequest = { confirmSearch = false }, title = { Text("Search the web?") },
            text = { Text("Claude will search for this barcode using credits. Only the barcode and product research instructions are sent. Verify the source before saving.") },
            confirmButton = { TextButton(onClick = { confirmSearch = false; error = null; searchRequest = code }) { Text("Search the web") } },
            dismissButton = {
                val cancelFocus = rememberModalEntryFocus()
                TextButton(onClick = { confirmSearch = false }, modifier = Modifier.focusRequester(cancelFocus)) { Text("Cancel") }
            })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when {
            searching -> "Searching the web…"
            request != null -> "Looking up barcode…"
            recheck != null -> "Recheck catalog"
            else -> "Type barcode number"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                if (request != null || searching) {
                    LinearProgressIndicator()
                } else {
                    val entryFocus = rememberModalEntryFocus()
                    val focusSearch = returnToSearch && missing && updateRequired == null && onSeedMiss == null && code != null && recheck == null
                    updateRequired?.let {
                        UpdateRequiredNotice(updates, it, "Update Ahaarly to use the online barcode catalog.")
                    }
                    if (updateRequired == null || recheck == null) {
                        OutlinedTextField(
                            input, { input = it; error = null; missing = false; unavailable = false; returnToSearch = false },
                            modifier = if (!focusSearch) Modifier.focusRequester(entryFocus) else Modifier,
                            colors = ahaarlyOutlinedFieldColors(), label = { Text("Barcode number") }, singleLine = true, readOnly = recheck != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = input.isNotBlank() && code == null,
                            // LK-27: the reason Look up is off, from the same check that enables it.
                            supportingText = if (entryIssue != null && recheck == null) {
                                { Text(entryIssue, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                            } else null,
                        )
                    }
                    error?.let { Text(it) }
                    val updateBlocked = updateRequired != null
                    if (missing && !updateBlocked) Text("Not in Ahaarly yet.")
                    val offered = missActions(hasCode = code != null, missing = missing, unavailable = unavailable,
                        updateBlocked = updateBlocked, seeding = onSeedMiss != null, recheck = recheck != null)
                    if (code != null) offered.forEach { offer ->
                        when (offer) {
                            MissAction.PHOTOGRAPH_LABEL -> TextButton(onClick = {
                                // A failed/blocked lookup is not proof that the product is absent.
                                if (onLabelCapture != null) onLabelCapture(code, missing && !updateBlocked)
                                else onCamera(code)
                            }) { Text("Photograph the label") }
                            MissAction.SEARCH_WEB -> TextButton(onClick = { returnToSearch = true; confirmSearch = true },
                                modifier = if (focusSearch) Modifier.focusRequester(entryFocus) else Modifier) { Text("Search the web") }
                            MissAction.ENTER_MANUALLY -> TextButton(onClick = {
                                val food = recheck?.food ?: MyFood(barcode = code)
                                latestMatch(BarcodeMatch(food, recheck?.id, editManually = true))
                            }) { Text("Enter manually") }
                        }
                    }
                    if (!missing && recheck == null) {
                        TextButton(onClick = { error = null; unavailable = false; returnToSearch = false; scanning = true }) { Text("Scan barcode") }
                    }
                }
            }
        },
        confirmButton = {
            if (!searching && request == null && !missing && (updateRequired == null || recheck == null)) {
                TextButton(enabled = code != null,
                    modifier = Modifier.semantics { entryIssue?.let { stateDescription = it } }, onClick = { request = code }) {
                    Text(when {
                        updateRequired != null -> "Look up saved food"
                        error != null -> "Try again"
                        else -> "Look up"
                    })
                }
            }
        },
        dismissButton = {
            val cancelFocus = if (request != null || searching) rememberModalEntryFocus() else null
            TextButton(onClick = onDismiss, modifier = cancelFocus?.let { Modifier.focusRequester(it) } ?: Modifier) { Text("Cancel") }
        },
    )
}

/** LK-27 / BC-04: why a typed barcode can't be looked up or attached yet; null when it is valid. */
internal fun barcodeEntryIssue(input: String): String? = when {
    input.isBlank() -> "Enter the barcode number."
    canonicalBarcode(input) == null -> "Enter a valid 8, 12, 13 or 14 digit barcode."
    else -> null
}
