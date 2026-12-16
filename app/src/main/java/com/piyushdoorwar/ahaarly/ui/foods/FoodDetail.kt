package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.Nutrient
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.model.macroSplit
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeNudgeLine
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.SegmentedBar
import com.piyushdoorwar.ahaarly.ui.components.SwatchRow
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlin.math.roundToInt

/** Spec 13: a saved food's own page with a macro split and a nutrition facts label. */
@Composable
internal fun FoodDetailPage(
    ref: FoodReference, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onUpdate: () -> Unit,
    barcodeMatch: Boolean = false, onRecheck: (() -> Unit)? = null,
    onAddBarcode: (() -> Unit)? = null, showBarcodeNudge: Boolean = false,
    onDismissBarcodeNudge: () -> Unit = {},
    modalActive: Boolean = false,
    catalogStatus: String? = null,
    onShareCatalog: (() -> Unit)? = null,
) {
    val colors = LocalAhaarlyColors.current
    val food = ref.food
    val editOpener = remember(ref.id) { FocusRequester() }
    val deleteOpener = remember(ref.id) { FocusRequester() }
    val barcodeOpener = remember(ref.id) { FocusRequester() }
    val recheckOpener = remember(ref.id) { FocusRequester() }
    val nudgeOpener = remember(ref.id) { FocusRequester() }
    val updateOpener = remember(ref.id) { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    modalFocus.RestoreWhenClosed(modalActive)
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader("", onBack) {
            if (onAddBarcode != null) HeaderIcon(AppIcons.packagedFood, "Add barcode", Modifier.focusRequester(barcodeOpener)) {
                modalFocus.capture(barcodeOpener, editOpener)
                onAddBarcode()
            }
            HeaderIcon(AppIcons.edit, "Edit ${food.label}", Modifier.focusRequester(editOpener)) {
                modalFocus.capture(editOpener)
                onEdit()
            }
            HeaderIcon(AppIcons.delete, "Delete ${food.label}", Modifier.focusRequester(deleteOpener), tint = colors.danger) {
                modalFocus.capture(deleteOpener, editOpener)
                onDelete()
            }
        }
        Column(
            Modifier.weight(1f).widthIn(max = ScreenContentWidth).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.l),
        ) {
            FoodIdentity(food, onRecheck?.let { action ->
                { modalFocus.capture(recheckOpener, editOpener); action() }
            }, Modifier.focusRequester(recheckOpener))
            FoodLabelInsights(food)
            SavedCatalogContribution(food, catalogStatus, onShareCatalog)
            if (showBarcodeNudge && onAddBarcode != null) BarcodeNudgeLine("Add barcode", true,
                { modalFocus.capture(nudgeOpener, editOpener); onAddBarcode() }, onDismissBarcodeNudge,
                scanModifier = Modifier.focusRequester(nudgeOpener))
            if (barcodeMatch) Text("This barcode is already in My Foods.", color = colors.muted)
            MacroSplit(food)
            NutritionFactsLabel(food)
        }
        PrimaryButton({ modalFocus.capture(updateOpener, editOpener); onUpdate() },
            Modifier.focusRequester(updateOpener).widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.m)) {
            Text("Update with AI")
        }
    }
}

@Composable
private fun SavedCatalogContribution(food: MyFood, state: String?, onShare: (() -> Unit)?) {
    if (state == null && onShare == null && food.barcode == null) return
    val colors = LocalAhaarlyColors.current
    val confirm = remember(food) { androidx.compose.runtime.mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        Text("Shared catalog", style = MaterialTheme.typography.titleSmall)
        Text(state?.let { com.piyushdoorwar.ahaarly.data.catalog.myFoodCatalogStatus(it) }
            ?: when {
                onShare != null -> "No catalog submission recorded on this device."
                food.source != MyFoodSource.LABEL_PHOTO -> "Not shared: no verified label-derived product data."
                else -> "Not shared: check brand, pack size and complete label nutrition."
            }, color = colors.muted)
        if (onShare != null && state !in setOf("pending", "submitted", "already_listed")) {
            androidx.compose.material3.TextButton(onClick = { confirm.value = true }) {
                Text(if (state == null) "Submit saved product" else "Review and retry")
            }
        }
    }
    if (confirm.value && onShare != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm.value = false },
        title = { Text("Share this saved product?") },
        text = { Text("Confirm that the barcode, brand, pack size and saved nutrition values match the printed label. Only product facts are shared for review, not your meals, photos or account details.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirm.value = false; onShare() }) { Text("Submit for review") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm.value = false }) { Text("Cancel") } },
    )
}

@Composable
private fun FoodIdentity(food: MyFood, onRecheck: (() -> Unit)?, recheckModifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val details: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                FoodInitialTile(food.name.orEmpty())
                Text(food.name ?: "Saved food", style = MaterialTheme.typography.headlineSmall, color = colors.ink)
            }
            val product = listOfNotNull(food.brand, food.size).joinToString(" · ")
            if (product.isNotBlank()) Text(product, style = MaterialTheme.typography.bodyLarge, color = colors.body)
            val capture = when (food.source) {
                MyFoodSource.LABEL_PHOTO -> "Read from a label photo"
                MyFoodSource.WEB_SEARCH -> "From a cited product page"
                MyFoodSource.AI_ESTIMATE -> "Estimated with AI"
                MyFoodSource.MANUAL -> "Entered manually"
                MyFoodSource.UNKNOWN -> null
            }
            capture?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted) }
            if (food.source == MyFoodSource.WEB_SEARCH)
                com.piyushdoorwar.ahaarly.ui.barcode.WebSourceLink(food.sourceUrl)
            food.issues().takeIf { it.isNotEmpty() }?.let {
                Text("Needs review: add ${it.joinToString(", ")} before using this food.", color = colors.warning)
            }
            if (food.aliases.isNotEmpty()) Text("Also called ${food.aliases.joinToString(", ")}",
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
    val barcode = food.barcode
    if (barcode == null || onRecheck == null) {
        details()
        return
    }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 300.dp * fontScale) {
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                Box(Modifier.weight(1f)) { details() }
                LinkedBarcode(barcode, onRecheck, recheckModifier)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                details()
                Box(Modifier.align(Alignment.End)) { LinkedBarcode(barcode, onRecheck, recheckModifier) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkedBarcode(barcode: String, onRecheck: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val label = "Re-check catalog"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                Icon(painterResource(AppIcons.packagedFood), null, Modifier.size(16.dp), tint = colors.muted)
                Text("Barcode", color = colors.muted, style = MaterialTheme.typography.labelMedium)
            }
            Text(barcode, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
        }
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
        ) { HeaderIcon(AppIcons.refresh, label, modifier, tint = colors.accent, onClick = onRecheck) }
    }
}

@Composable
private fun MacroSplit(food: MyFood) {
    val colors = LocalAhaarlyColors.current
    val split = macroSplit(food.nutrients)
    val swatches = listOf(colors.series1, colors.series2, colors.series3)
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Text("Calories from macros", style = MaterialTheme.typography.titleSmall, color = colors.ink)
        SegmentedBar(split.zip(swatches) { part, color -> color to part.kcal },
            split.joinToString { "${it.nutrient.label} ${(it.share * 100).roundToInt()} percent" })
        split.zip(swatches).forEach { (part, color) ->
            SwatchRow(color, part.nutrient.label, "${displayAmount(part.grams, "g")} g", "${(part.share * 100).roundToInt()}%")
        }
    }
}

/** Spec 13: a label in the app's colours, laid out like a printed nutrition facts panel. */
@Composable
internal fun NutritionFactsLabel(food: MyFood) {
    val colors = LocalAhaarlyColors.current
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surface, border = BorderStroke(2.dp, colors.ink)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.m)) {
            Text("Nutrition facts", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.ink)
            Rule(1.dp)
            Row(Modifier.fillMaxWidth().padding(vertical = AhaarlySpacing.xs)) {
                Text("Serving size", Modifier.weight(1f), fontWeight = FontWeight.Bold, color = colors.ink)
                val equivalent = food.equivalent_amount?.let { " (${displayAmount(it, food.equivalent_unit)} ${food.equivalent_unit.orEmpty()})" }.orEmpty()
                Text(food.serving + equivalent, fontWeight = FontWeight.Bold, color = colors.ink)
            }
            Rule(8.dp)
            Text("Amount per serving", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.ink)
            Row(Modifier.fillMaxWidth()) {
                Text("Calories", Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = colors.ink)
                Text(food.nutrients["kcal"]?.let(::displayAmount) ?: "-", Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
                    color = colors.ink)
            }
            Rule(4.dp)
            NutrientCatalog.labelMain.filter { it.nutrient.key in food.nutrients }.forEachIndexed { index, line ->
                if (index > 0) Rule(1.dp)
                LabelRow(line.nutrient, food.nutrients.getValue(line.nutrient.key), bold = !line.indented, indent = if (line.indented) 16.dp else 0.dp)
            }
            val rest = NutrientCatalog.labelRest.filter { it.key in food.nutrients }
            if (rest.isNotEmpty()) {
                Rule(8.dp)
                rest.forEachIndexed { index, nutrient ->
                    if (index > 0) Rule(1.dp)
                    LabelRow(nutrient, food.nutrients.getValue(nutrient.key), bold = false, indent = 0.dp, valueRight = true)
                }
            }
        }
    }
}

@Composable
private fun LabelRow(nutrient: Nutrient, value: Double, bold: Boolean, indent: Dp, valueRight: Boolean = false) {
    val colors = LocalAhaarlyColors.current
    val amount = "${displayAmount(value, nutrient.unit.symbol)} ${nutrient.unit.symbol}"
    val style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth().padding(start = indent, top = AhaarlySpacing.xs, bottom = AhaarlySpacing.xs)) {
        Text(nutrient.label, Modifier.alignByBaseline(), style = style,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = colors.ink)
        if (valueRight) Spacer(Modifier.weight(1f)) else Spacer(Modifier.width(AhaarlySpacing.s))
        Text(amount, Modifier.alignByBaseline().then(if (valueRight) Modifier else Modifier.weight(1f)), color = colors.ink,
            style = style)
    }
}

@Composable
private fun Rule(thickness: Dp) {
    HorizontalDivider(Modifier.padding(vertical = if (thickness > 1.dp) AhaarlySpacing.xs else 0.dp), thickness = thickness,
        color = LocalAhaarlyColors.current.ink)
}
