package com.piyushdoorwar.ahaarly.ui.barcode

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.components.SlowLoading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.piyushdoorwar.ahaarly.core.barcode.MissAction
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.barcode.missActions
import com.piyushdoorwar.ahaarly.core.insight.InsightV2Result
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.update.UpdateRequiredNotice
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel

internal data class BarcodeMatch(
    val food: MyFood,
    val savedId: String? = null,
    val fromCatalog: Boolean = false,
    val catalogVersion: Int? = null,
    val editManually: Boolean = false,
    val webResult: Boolean = false,
    val printedServing: Double? = null,
    val nutritionInsights: InsightV2Result? = null,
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
    vm: BarcodeLookupViewModel = viewModel(),
) {
    val updateRequired by updates.required.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val latestMatch by rememberUpdatedState(onMatch)
    val latestUnauthorized by rememberUpdatedState(onUnauthorized)
    val latestSeedMiss by rememberUpdatedState(onSeedMiss)
    val dismissAndReset = { vm.reset(); onDismiss() }

    val sessionKey = "${recheck?.id.orEmpty()}|${recheck?.food?.barcode.orEmpty()}|${onSeedMiss != null}"
    // The ViewModel default is scanning; hold the first frame until it matches this session (recheck never scans).
    var ready by remember(sessionKey) { mutableStateOf(false) }
    LaunchedEffect(sessionKey) {
        vm.ensureInitialized(sessionKey, recheck, onSeedMiss != null)
        ready = true
    }

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is BarcodeLookupEvent.Match -> {
                    vm.reset()
                    latestMatch(event.match)
                }
                is BarcodeLookupEvent.Unauthorized -> latestUnauthorized(event.statusCode, event.sessionToken)
                is BarcodeLookupEvent.SeedMiss -> {
                    vm.reset()
                    latestSeedMiss?.invoke(event.barcode)
                }
            }
        }
    }

    if (!ready) return

    val code = canonicalBarcode(state.input)
    val entryIssue = barcodeEntryIssue(state.input)

    if (state.scanning) {
        BarcodeScannerSheet(
            onClose = dismissAndReset,
            onManual = { vm.setScanning(false) },
            onResult = { scanned -> vm.onScanned(scanned, recheck, onSeedMiss != null) },
        )
        return
    }

    if (state.confirmSearch) {
        AskDialog(onDismissRequest = vm::dismissConfirmSearch, title = { Text("Search the web?") },
            text = { Text("Claude will search for this barcode using credits. Only the barcode and product research instructions are sent. Verify the source before saving.") },
            confirmButton = { TextButton(onClick = { code?.let(vm::searchWeb) }) { Text("Search the web") } },
            dismissButton = {
                val cancelFocus = rememberModalEntryFocus()
                TextButton(onClick = vm::dismissConfirmSearch, modifier = Modifier.focusRequester(cancelFocus)) { Text("Cancel") }
            })
        return
    }
    AskDialog(
        onDismissRequest = dismissAndReset,
        title = { Text(when {
            state.searching -> "Searching the web…"
            state.lookingUp -> "Looking up barcode…"
            recheck != null -> "Recheck catalog"
            else -> "Type barcode number"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                if (state.lookingUp || state.searching) {
                    LinearProgressIndicator()
                    SlowLoading("Cancel", dismissAndReset)
                } else {
                    val entryFocus = rememberModalEntryFocus()
                    val focusSearch = state.returnToSearch && state.missing && updateRequired == null && onSeedMiss == null && code != null && recheck == null
                    updateRequired?.let {
                        UpdateRequiredNotice(updates, it, "Update Ahaarly to use the online barcode catalog.")
                    }
                    if (updateRequired == null || recheck == null) {
                        OutlinedTextField(
                            state.input, vm::setInput,
                            modifier = if (!focusSearch) Modifier.focusRequester(entryFocus) else Modifier,
                            colors = ahaarlyOutlinedFieldColors(), label = { Text("Barcode number") }, singleLine = true, readOnly = recheck != null,
                            // LK-90: Search looks the code up once it is complete.
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number,
                                imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                                if (!state.searching && !state.lookingUp && !state.missing)
                                    code?.let { vm.lookup(it, viaScan = false, recheck = recheck, hasSeedMiss = onSeedMiss != null) }
                            }),
                            isError = state.input.isNotBlank() && code == null,
                            // LK-27: the reason Look up is off, from the same check that enables it.
                            supportingText = if (entryIssue != null && recheck == null) {
                                { Text(entryIssue, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                            } else null,
                        )
                    }
                    // LK-84: the failed status line, read once.
                    state.error?.let { com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine(it,
                        com.piyushdoorwar.ahaarly.ui.components.ActivityStatus.FAILED, live = true) }
                    val updateBlocked = updateRequired != null
                    if (state.missing && !updateBlocked) Text("Not in Ahaarly yet.")
                    val offered = missActions(hasCode = code != null, missing = state.missing, unavailable = state.unavailable,
                        updateBlocked = updateBlocked, seeding = onSeedMiss != null, recheck = recheck != null)
                    if (code != null) offered.forEach { offer ->
                        when (offer) {
                            MissAction.PHOTOGRAPH_LABEL -> TextButton(onClick = {
                                // A failed/blocked lookup is not proof that the product is absent.
                                vm.reset()
                                if (onLabelCapture != null) onLabelCapture(code, state.missing && !updateBlocked)
                                else onCamera(code)
                            }) { Text("Photograph the label") }
                            MissAction.SEARCH_WEB -> TextButton(onClick = vm::openConfirmSearch,
                                modifier = if (focusSearch) Modifier.focusRequester(entryFocus) else Modifier) { Text("Search the web") }
                            MissAction.ENTER_MANUALLY -> TextButton(onClick = {
                                val food = recheck?.food ?: MyFood(barcode = code)
                                vm.reset()
                                latestMatch(BarcodeMatch(food, recheck?.id, editManually = true))
                            }) { Text("Enter manually") }
                        }
                    }
                    if (!state.missing && recheck == null) {
                        TextButton(onClick = { vm.setScanning(true) }) { Text("Scan barcode") }
                    }
                }
            }
        },
        confirmButton = {
            if (!state.searching && !state.lookingUp && !state.missing && (updateRequired == null || recheck == null)) {
                TextButton(enabled = code != null,
                    modifier = Modifier.semantics { entryIssue?.let { stateDescription = it } },
                    onClick = { code?.let { vm.lookup(it, viaScan = false, recheck = recheck, hasSeedMiss = onSeedMiss != null) } }) {
                    Text(when {
                        updateRequired != null -> "Look up saved food"
                        state.error != null -> "Try again"
                        else -> "Look up"
                    })
                }
            }
        },
        dismissButton = {
            val cancelFocus = if (state.lookingUp || state.searching) rememberModalEntryFocus() else null
            TextButton(onClick = dismissAndReset, modifier = cancelFocus?.let { Modifier.focusRequester(it) } ?: Modifier) { Text("Cancel") }
        },
    )
}

/** LK-27 / BC-04: why a typed barcode can't be looked up or attached yet; null when it is valid. */
internal fun barcodeEntryIssue(input: String): String? = when {
    input.isBlank() -> "Enter the barcode number."
    canonicalBarcode(input) == null -> "Enter a valid 8, 12, 13 or 14 digit barcode."
    else -> null
}
