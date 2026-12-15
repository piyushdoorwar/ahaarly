package com.piyushdoorwar.ahaarly.ui.foods

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.barcode.*
import com.piyushdoorwar.ahaarly.core.insight.LabelInsightsV2
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.CatalogCompactInsights
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.CancellationException
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

/** Explicit searches only; offline results are never guessed from saved foods. */
@Composable
internal fun CatalogDiscovery(onDismiss: () -> Unit, onMatch: (BarcodeMatch) -> Unit) {
    val app = LocalContext.current.applicationContext as AhaarlyApp
    val colors = LocalAhaarlyColors.current
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var filtersOpen by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<CatalogDiscoveryRequest?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<CatalogDiscoveryPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf(emptyList<CatalogDiscoveryHit>()) }
    var examined by remember { mutableIntStateOf(0) }
    var incomplete by remember { mutableIntStateOf(0) }
    val thresholds = remember { LabelInsightsV2.thresholds() }
    fun submit(next: CatalogDiscoveryRequest) {
        if (next.offset == 0) {
            results = emptyList(); examined = 0; incomplete = 0; page = null
        }
        error = null
        request = next
        busy = true
        generation++
    }
    LaunchedEffect(generation) {
        val search = request ?: return@LaunchedEffect
        try {
            val session = app.container.sessions.useSaved()
            if (session == null) { error = "Sign in to search the catalog."; return@LaunchedEffect }
            val response = app.container.authClient.discoverCatalog(search, session)
            results = (results + response.products).distinctBy { it.barcode }
            examined += response.examined
            incomplete += response.incomplete
            page = response
        } catch (e: CancellationException) { throw e }
        catch (e: BackendAuthClient.AuthHttpException) {
            error = when (e.statusCode) {
                401, 403 -> "Sign in again to search the catalog."
                429 -> e.retryMessage()
                BackendAuthClient.UPDATE_REQUIRED -> "Update Ahaarly to search the catalog."
                else -> "Catalog search unavailable. Try again."
            }
        } catch (_: Exception) { error = "Could not search the catalog. Check your connection and retry." }
        finally { busy = false }
    }
    LaunchedEffect(opening) {
        val code = opening ?: return@LaunchedEffect
        try {
            val session = app.container.sessions.useSaved()
            if (session == null) { error = "Sign in again to open this product."; return@LaunchedEffect }
            val product = app.container.authClient.lookupBarcode(code, session)
            onMatch(BarcodeMatch(product.asFood(), fromCatalog = true, catalogVersion = product.version,
                nutritionInsights = product.nutritionInsights(),
                printedServing = product.product.servingSize?.let(::parsePackMeasure)
                    ?.takeIf { it.basis.unit == product.product.basis }?.amount))
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Could not open the current product. It may have changed; search again." }
        finally { opening = null }
    }
    ActionSheet(onDismiss, title = "Discover catalog") {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            item {
                Text("Search approved products. Selected nutrition labels must all match.", color = colors.muted)
                OutlinedTextField(query, { query = it.take(200) }, Modifier.fillMaxWidth(),
                    label = { Text("Product, brand or barcode") }, singleLine = true,
                    colors = ahaarlyOutlinedFieldColors(), enabled = !busy && opening == null)
                FlowRow {
                    TextButton(onClick = { filtersOpen = !filtersOpen }, modifier = Modifier.heightIn(min = 48.dp), enabled = !busy && opening == null) {
                        Text("Nutrition filters (" + selected.size + ")")
                    }
                    TextButton(onClick = {
                        query = ""; selected = emptySet(); request = null; page = null
                        results = emptyList(); examined = 0; incomplete = 0; error = null
                    }, modifier = Modifier.heightIn(min = 48.dp), enabled = !busy && opening == null) { Text("Clear") }
                }
                if (filtersOpen) FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                    thresholds.forEach { rule ->
                        FilterChip(rule.id in selected, {
                            selected = if (rule.id in selected) selected - rule.id else selected + rule.id
                        }, modifier = Modifier.heightIn(min = 48.dp), label = { ChipLabel(if (rule.id == "contains_trans_fat") "Trans-fat concern" else rule.label) },
                            enabled = !busy && opening == null)
                    }
                }
                TextButton(onClick = { submit(CatalogDiscoveryRequest(query.trim(), selected.sorted())) },
                    modifier = Modifier.heightIn(min = 48.dp), enabled = !busy && opening == null) { Text("Search catalog") }
                if (busy || opening != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (busy) "Searching catalog…" else "Opening current product…", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
                }
                val changed = request?.let { it.query != query.trim() || it.labelIds.toSet() != selected } == true
                if (changed) Text("Showing previous search results. Search again to apply your changes.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning)
                if (incomplete > 0) Text("$incomplete of $examined checked products have incomplete nutrition data for this search.",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning, style = MaterialTheme.typography.bodySmall)
                if (!busy && page != null && results.isEmpty()) Text(
                    if (page?.nextOffset != null) "No matches in the batches checked so far. More products remain."
                    else if (incomplete > 0) "No verified matches. Some products could not be checked."
                    else "No matching products.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
            }
            if (results.isNotEmpty()) item {
                Text("${results.size} matching products loaded", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall)
            }
            items(results, key = { it.barcode }) { hit ->
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
                    border = BorderStroke(1.dp, colors.border)) {
                    Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                        Text(hit.name, style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(hit.brand, hit.quantity).joinToString(" · "), color = colors.muted)
                        CatalogCompactInsights(hit)
                        TextButton(onClick = { opening = hit.barcode }, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "View details for ${hit.name}" }, enabled = !busy && opening == null) {
                            Text("View details")
                        }
                    }
                }
            }
            item {
                error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning) }
                val current = request
                val unchanged = current != null && current.query == query.trim() && current.labelIds.toSet() == selected
                if (error != null && unchanged && current != null)
                    TextButton(onClick = { submit(current) }, modifier = Modifier.heightIn(min = 48.dp), enabled = !busy && opening == null) { Text("Retry search") }
                val next = page?.nextOffset
                if (next != null && unchanged && current != null && error == null)
                    TextButton(onClick = { submit(current.copy(offset = next)) }, modifier = Modifier.heightIn(min = 48.dp), enabled = !busy && opening == null) {
                        Text("Check next batch")
                    }
                Text("Experimental nutrition information. No badge does not mean low or safe.",
                    style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
        }
    }
}
