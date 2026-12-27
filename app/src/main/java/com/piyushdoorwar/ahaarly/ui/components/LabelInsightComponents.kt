package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalUriHandler
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.insight.foodInsightInput
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.piyushdoorwar.ahaarly.core.insight.InsightLabel
import com.piyushdoorwar.ahaarly.core.insight.InsightResult
import com.piyushdoorwar.ahaarly.core.insight.LabelInsights
import com.piyushdoorwar.ahaarly.core.insight.LabelInsightsV2
import com.piyushdoorwar.ahaarly.core.insight.InsightV2Result
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.math.BigDecimal

// The root observes the persisted setting; all surfaces use the same value.
internal val LocalShowLabelInsights = staticCompositionLocalOf { false }

@Composable
internal fun FoodLabelInsights(food: MyFood, compact: Boolean = false,
    capture: Boolean = false, catalog: Boolean = false, printedServing: Double? = null,
    catalogInsights: InsightV2Result? = null) {
    val enabled = LocalShowLabelInsights.current
    val uri = LocalUriHandler.current
    if (catalog) {
        if (enabled) {
            if (catalogInsights == null) {
                if (!compact) Text("Nutrition insights not checked: approved product data is unavailable or not applicable.",
                    style = MaterialTheme.typography.bodySmall, color = LocalAhaarlyColors.current.muted)
            } else NutritionInsightAccess(food.name.orEmpty().ifBlank { "Packaged food" }, food.unit.orEmpty(),
                catalogInsights, enabled, { uri.openUri(LABEL_INSIGHT_TERMS_URL) }, compact)
        }
        return
    }
    if (capture) {
        if (enabled && !compact && food.source != com.piyushdoorwar.ahaarly.core.model.MyFoodSource.AI_ESTIMATE)
            Text("Nutrition insights not checked: pack classification and values need verification.",
                style = MaterialTheme.typography.bodySmall, color = LocalAhaarlyColors.current.muted)
        return
    }
    val input = remember(food, capture, catalog, printedServing) {
        foodInsightInput(food, capture, catalog, printedServing)
    } ?: return
    val result = remember(input, enabled) { if (enabled) LabelInsights.evaluate(input) else null }
    LabelInsightAccess(food.name.orEmpty().ifBlank { "Packaged food" }, input.basis, result, enabled,
        onOpenTerms = { uri.openUri(LABEL_INSIGHT_TERMS_URL) }, compact = compact)
}

internal const val LABEL_INSIGHT_TERMS_URL = "https://ahaarly.com/terms/"
internal const val LABEL_INSIGHT_NOTE = "Experimental. Worked out by Ahaarly from the label values we hold, using published thresholds. It is not an FSSAI label or rating, and it can be wrong. If a value is missing or misread, a label may not show, so no label does not mean low. General information, not medical advice. Check the pack for the final word."

internal fun showInsightRow(enabled: Boolean, result: InsightResult?, compact: Boolean): Boolean =
    enabled && result != null && (result.labels.isNotEmpty() ||
        !compact && (result.notChecked.isNotEmpty() || result.inconsistent.isNotEmpty()))

private fun amount(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

/** LI-10..14: first sight shows wrapping badges; compact rows only show the info action. */
@Composable
internal fun LabelInsightAccess(
    name: String, basis: String, result: InsightResult?, enabled: Boolean,
    onOpenTerms: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false,
) {
    var opened by remember(name, basis, result) { mutableStateOf(false) }
    val opener = remember(name, basis, result) { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    LaunchedEffect(enabled) { if (!enabled) opened = false }
    modalFocus.RestoreWhenClosed(opened && enabled)
    if (!showInsightRow(enabled, result, compact) || result == null) return
    if (compact) {
        InsightInfoButton(Modifier.focusRequester(opener)) { modalFocus.capture(opener); opened = true }
    } else {
        FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            result.labels.forEach { label -> InsightPill(label.label, label.kind) }
            InsightInfoButton(Modifier.focusRequester(opener)) { modalFocus.capture(opener); opened = true }
        }
    }
    if (opened) LabelInsightSheet(name, basis, result, onOpenTerms) { opened = false }
}

@Composable
private fun InsightInfoButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Icon(painterResource(AppIcons.info), contentDescription = "About these labels",
            modifier = Modifier.size(16.dp), tint = colors.muted)
    }
}

@Composable
private fun InsightPill(text: String, kind: String) {
    val colors = LocalAhaarlyColors.current
    val tint = when (kind) { "warning" -> colors.danger; "positive" -> colors.accent; else -> colors.muted }
    Surface(shape = CircleShape, color = if (kind == "positive") colors.primaryTint else colors.surfaceRaised,
        border = BorderStroke(1.dp, tint)) {
        Row(Modifier.padding(horizontal = AhaarlySpacing.s, vertical = AhaarlySpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(if (kind == "positive") AppIcons.check else AppIcons.info), null, Modifier.size(14.dp), tint = tint)
            Text(text, color = tint, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LabelInsightSheet(name: String, basis: String, result: InsightResult,
    onOpenTerms: () -> Unit, onDismiss: () -> Unit) {
    var methodology by remember { mutableStateOf(false) }
    val colors = LocalAhaarlyColors.current
    ActionSheet(onDismiss = onDismiss, title = if (methodology) "How these are worked out" else name, ownScroll = true) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = AhaarlySpacing.xl, vertical = AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            InsightPill("Experimental", "neutral")
            if (methodology) {
                Text("Warnings use strict limits; positive labels and trans fat use inclusive limits. A printed serving over 100 g or 150 mL can also trigger a warning.", color = colors.body)
                LabelInsights.thresholds().forEach { rule ->
                    val comparison = if (rule.inclusive) "≥" else ">"
                    Column {
                        Text(rule.label, style = MaterialTheme.typography.titleSmall)
                        Text("Per 100 g: $comparison ${amount(rule.food)} ${rule.unit} · Per 100 mL: $comparison ${amount(rule.drink)} ${rule.unit}", color = colors.body)
                        if (rule.foodPortion != null && rule.drinkPortion != null)
                            Text("Large serving: > ${amount(rule.foodPortion)} ${rule.unit} (food) · > ${amount(rule.drinkPortion)} ${rule.unit} (drink)", color = colors.muted)
                    }
                }
                Text("UK front-of-pack criteria for sugar, fat, saturated fat and salt. FSSAI claim conditions for trans fat, protein and fibre. Salt is calculated from sodium.", color = colors.body)
                Text("Ruleset: ${LabelInsights.rulesetId}", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                TextButton(onClick = { methodology = false }) { Text("Back to labels") }
            } else {
                result.labels.forEach { label -> InsightExplanation(label, basis) }
                result.notChecked.forEach { key ->
                    Text("Not checked: ${NutrientCatalog[key]?.label?.lowercase() ?: key} is not on record.", color = colors.muted)
                }
                if (result.inconsistent.isNotEmpty())
                    Text("Not checked: the pack's figures don't add up for " +
                        result.inconsistent.joinToString { NutrientCatalog[it]?.label?.lowercase() ?: it } + ".", color = colors.warning)
                TextButton(onClick = { methodology = true }) { Text("How these are worked out") }
            }
            Text(LABEL_INSIGHT_NOTE, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            TextButton(onClick = onOpenTerms) { Text("Terms of Service") }
        }
    }
}

@Composable
private fun InsightExplanation(label: InsightLabel, basis: String) {
    val colors = LocalAhaarlyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        InsightPill(label.label, label.kind)
        Text("${amount(label.per100)} ${label.unit} per 100 $basis", color = colors.body)
        if (label.rule == "portion" && label.serving != null) {
            Text("A ${amount(label.serving)} $basis serving has ${amount(label.value)} ${label.unit}. Limit: ${amount(label.limit)} ${label.unit} per serving.", color = colors.body)
        } else {
            Text("Limit: ${amount(label.limit)} ${label.unit} per 100 $basis", color = colors.body)
        }
        label.energyPercent?.let { Text("$it% of calories", color = colors.body) }
        Text(label.source, style = MaterialTheme.typography.bodySmall, color = colors.muted)
    }
}


/** Never attach an approved result to changed identity, source or nutrient data. Aliases are harmless. */
internal fun sameInsightValues(before: MyFood, after: MyFood): Boolean =
    before.sameProductValues(after) && before.barcode == after.barcode &&
        before.source == after.source && before.sourceUrl == after.sourceUrl &&
        before.equivalent_amount == after.equivalent_amount && before.equivalent_unit == after.equivalent_unit

internal fun showNutritionInsightRow(enabled: Boolean, result: InsightV2Result?, compact: Boolean): Boolean =
    enabled && result != null && (result.labels.isNotEmpty() || !compact)

internal fun nutritionInsightLabel(label: InsightLabel, basis: String): String =
    if (label.id == "contains_trans_fat") "Trans fat ≥0.2 g/100 $basis" else label.label

@Composable
private fun NutritionInsightAccess(name: String, basis: String, result: InsightV2Result,
    enabled: Boolean, onOpenTerms: () -> Unit, compact: Boolean) {
    var opened by remember(name, basis, result) { mutableStateOf(false) }
    val opener = remember(name, basis, result) { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    LaunchedEffect(enabled) { if (!enabled) opened = false }
    modalFocus.RestoreWhenClosed(opened && enabled)
    if (!showNutritionInsightRow(enabled, result, compact)) return
    val colors = LocalAhaarlyColors.current
    if (compact) {
        InsightInfoButton(Modifier.focusRequester(opener)) { modalFocus.capture(opener); opened = true }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            Text("Nutrition insights", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                result.labels.forEach { label -> InsightPill(nutritionInsightLabel(label, basis), label.kind) }
                InsightInfoButton(Modifier.focusRequester(opener)) { modalFocus.capture(opener); opened = true }
            }
            if (result.labels.isEmpty()) Text(
                if (result.checks.any { it.reason == "classification_or_basis" }) "Not checked: product classification or basis is unverified."
                else "No badges from the available values. This does not mean low or safe.",
                style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
    }
    if (opened) NutritionInsightSheet(name, basis, result, onOpenTerms) { opened = false }
}

@Composable
private fun NutritionInsightSheet(name: String, basis: String, result: InsightV2Result,
    onOpenTerms: () -> Unit, onDismiss: () -> Unit) {
    var methodology by remember { mutableStateOf(false) }
    val colors = LocalAhaarlyColors.current
    val thresholds = remember { LabelInsightsV2.thresholds() }
    val rules = remember(thresholds) { thresholds.associateBy { it.id } }
    ActionSheet(onDismiss = onDismiss, title = if (methodology) "How these are worked out" else name, ownScroll = true) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = AhaarlySpacing.xl, vertical = AhaarlySpacing.s),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            InsightPill("Experimental", "neutral")
            if (methodology) {
                Text("Food and drink require verified classification. Protein uses a fixed 54 g adult reference, not your personal goal. Missing values are not zero.", color = colors.body)
                thresholds.forEach { rule ->
                    val comparator = when (rule.comparison) { "gte" -> "≥"; "lte" -> "≤"; else -> ">" }
                    Column {
                        Text(rule.label, style = MaterialTheme.typography.titleSmall)
                        Text("Per 100 g: $comparator ${amount(rule.food)} ${rule.unit} · Per 100 mL: $comparator ${amount(rule.drink)} ${rule.unit}", color = colors.body)
                        if (rule.foodPortion != null && rule.drinkPortion != null)
                            Text("Large serving: > ${amount(rule.foodPortion)} ${rule.unit} (food) · > ${amount(rule.drinkPortion)} ${rule.unit} (drink)", color = colors.muted)
                        rule.energyMaxPercent?.let { Text("Also ≤ ${amount(it)}% of energy", color = colors.body) }
                        Text(rule.source, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                }
                Text("Salt is calculated from sodium. Ordinary trans-fat criterion does not apply to edible oils and fats. Warning thresholds are interim UK criteria, not official Indian warnings.", color = colors.body)
                TextButton(onClick = { methodology = false }) { Text("Back to labels") }
            } else {
                for ((kind, title) in listOf("warning" to "Nutrients of concern", "positive" to "Nutritional strengths")) {
                    val group = result.labels.filter { it.kind == kind }
                    if (group.isNotEmpty()) {
                        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                        group.forEach { label ->
                            InsightExplanation(label.copy(label = nutritionInsightLabel(label, basis)), basis)
                            if (label.id == "low_saturated_fat")
                                Text("Also meets the limit of 10% of energy from saturated fat.", color = colors.body)
                        }
                    }
                }
                if (result.checks.any { it.reason == "classification_or_basis" })
                    Text("Not checked: product classification or nutrition basis is not verified.", color = colors.muted)
                result.checks.filter { it.outcome == "not_checked" && it.reason != "classification_or_basis" }.forEach { check ->
                    val nutrient = NutrientCatalog[check.reason.orEmpty()]?.label?.lowercase() ?: check.reason.orEmpty()
                    Text("Not checked: ${rules[check.id]?.label ?: check.id} — missing or inconsistent $nutrient.", color = colors.warning)
                }
                result.checks.filter { it.outcome == "not_applicable" }.forEach { check ->
                    Text("Not applicable: ${rules[check.id]?.label ?: check.id} (edible oils and fats).", color = colors.muted)
                }
                result.suppressed.filter { it.id.startsWith("low_") }.forEach { label ->
                    Text("${label.label}: ${amount(label.per100)} ${label.unit} per 100 $basis meets the low threshold, but a serving warning takes precedence.", color = colors.muted)
                }
                Text("Dietary information: not evaluated in this ruleset.", color = colors.muted)
                TextButton(onClick = { methodology = true }) { Text("How these are worked out") }
            }
            Text("Ruleset: ${result.ruleset}", style = MaterialTheme.typography.bodySmall, color = colors.muted)
            Text(LABEL_INSIGHT_NOTE, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            TextButton(onClick = onOpenTerms) { Text("Terms of Service") }
        }
    }
}


/** LI-27a: compact approved search results. More warnings can never be hidden behind strengths. */
@Composable
internal fun CatalogCompactInsights(hit: com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryHit) {
    if (!LocalShowLabelInsights.current) return
    val colors = LocalAhaarlyColors.current
    val compact = remember(hit.labelIds) { com.piyushdoorwar.ahaarly.core.barcode.compactNutritionLabels(hit.labelIds) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs),
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        compact.visible.forEach { rule ->
            InsightPill(if (rule.id == "contains_trans_fat") rule.label + " " + hit.basis.orEmpty() else rule.label, rule.kind)
        }
        if (compact.moreConcerns > 0) InsightPill("+${compact.moreConcerns} more concerns", "warning")
        if (compact.moreStrengths > 0) InsightPill("+${compact.moreStrengths} more strengths", "positive")
    }
    if (hit.incomplete) Text("Some nutrition checks unavailable", color = colors.warning,
        style = MaterialTheme.typography.bodySmall)
    if (compact.visible.isEmpty() && !hit.incomplete)
        Text("No applicable badges from this data", color = colors.muted, style = MaterialTheme.typography.bodySmall)
}
