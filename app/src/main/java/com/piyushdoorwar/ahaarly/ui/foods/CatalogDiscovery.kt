package com.piyushdoorwar.ahaarly.ui.foods

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryRequest
import com.piyushdoorwar.ahaarly.core.insight.LabelInsightsV2
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.LoadingBlocks
import com.piyushdoorwar.ahaarly.ui.components.LoadingRows
import com.piyushdoorwar.ahaarly.ui.components.CatalogCompactInsights
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** Explicit searches only; offline results are never guessed from saved foods. */
@Composable
internal fun CatalogDiscovery(
    onDismiss: () -> Unit,
    onMatch: (BarcodeMatch) -> Unit,
    vm: CatalogDiscoveryViewModel = viewModel(),
) {
    val colors = LocalAhaarlyColors.current
    val state by vm.state.collectAsStateWithLifecycle()
    val latestMatch by rememberUpdatedState(onMatch)
    val thresholds = remember { LabelInsightsV2.thresholds() }

    LaunchedEffect(vm) {
        vm.matches.collect { match ->
            latestMatch(match)
        }
    }

    ActionSheet(onDismiss, title = "Discover catalog", ownScroll = true) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            item {
                Text("Search approved products. Selected nutrition labels must all match.", color = colors.muted)
                OutlinedTextField(state.query, vm::setQuery, Modifier.fillMaxWidth(),
                    label = { Text("Product, brand or barcode") }, singleLine = true,
                    // LK-90: the keyboard's Search runs the same search as the button.
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                        if (!state.busy && state.opening == null) vm.submit(CatalogDiscoveryRequest(state.query.trim(), state.selected.sorted()))
                    }),
                    colors = ahaarlyOutlinedFieldColors(), enabled = !state.busy && state.opening == null)
                FlowRow {
                    TextButton(onClick = vm::toggleFilters, modifier = Modifier.heightIn(min = 48.dp), enabled = !state.busy && state.opening == null) {
                        Text("Nutrition filters (" + state.selected.size + ")")
                    }
                    TextButton(onClick = vm::clear, modifier = Modifier.heightIn(min = 48.dp), enabled = !state.busy && state.opening == null) { Text("Clear") }
                }
                if (state.filtersOpen) FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                    thresholds.forEach { rule ->
                        AhaarlyFilterChip(rule.id in state.selected, { vm.toggleLabel(rule.id) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            label = { ChipLabel(if (rule.id == "contains_trans_fat") "Trans-fat concern" else rule.label) },
                            enabled = !state.busy && state.opening == null)
                    }
                }
                TextButton(onClick = { vm.submit(CatalogDiscoveryRequest(state.query.trim(), state.selected.sorted())) },
                    modifier = Modifier.heightIn(min = 48.dp), enabled = !state.busy && state.opening == null) { Text("Search catalog") }
                if (state.busy || state.opening != null) {
                    // UC-26: rows where the results will stand; results already here stay, with one quiet line.
                    if (state.busy && state.results.isEmpty()) LoadingBlocks("catalog results", LoadingRows)
                    else Text(if (state.busy) "Searching catalog…" else "Opening current product…", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
                }
                val changed = state.request?.let { it.query != state.query.trim() || it.labelIds.toSet() != state.selected } == true
                if (changed) Text("Showing previous search results. Search again to apply your changes.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning)
                if (state.incomplete > 0) Text("${state.incomplete} of ${state.examined} checked products have incomplete nutrition data for this search.",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning, style = MaterialTheme.typography.bodySmall)
                if (!state.busy && state.page != null && state.results.isEmpty()) Text(
                    if (state.page?.nextOffset != null) "No matches in the batches checked so far. More products remain."
                    else if (state.incomplete > 0) "No verified matches. Some products could not be checked."
                    else "No products match. Try the brand name, or scan the barcode.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
            }
            if (state.results.isNotEmpty()) item {
                Text("${state.results.size} matching products loaded", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall)
            }
            items(state.results, key = { it.barcode }) { hit ->
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
                    border = BorderStroke(1.dp, colors.border)) {
                    Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                        Text(hit.name, style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(hit.brand, hit.quantity).joinToString(" · "), color = colors.muted)
                        CatalogCompactInsights(hit)
                        TextButton(onClick = { vm.openProduct(hit.barcode) }, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "View details for ${hit.name}" }, enabled = !state.busy && state.opening == null) {
                            Text("View details")
                        }
                    }
                }
            }
            item {
                state.error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning) }
                val current = state.request
                val unchanged = current != null && current.query == state.query.trim() && current.labelIds.toSet() == state.selected
                if (state.error != null && unchanged && current != null)
                    TextButton(onClick = { vm.submit(current) }, modifier = Modifier.heightIn(min = 48.dp), enabled = !state.busy && state.opening == null) { Text("Retry") }
                val next = state.page?.nextOffset
                if (next != null && unchanged && current != null && state.error == null)
                    TextButton(onClick = { vm.submit(current.copy(offset = next)) }, modifier = Modifier.heightIn(min = 48.dp), enabled = !state.busy && state.opening == null) {
                        Text("Check next batch")
                    }
                Text("Experimental nutrition information. No badge does not mean low or safe.",
                    style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
        }
    }
}
