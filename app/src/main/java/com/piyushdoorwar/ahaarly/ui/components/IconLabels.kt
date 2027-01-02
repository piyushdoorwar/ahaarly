package com.piyushdoorwar.ahaarly.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@DrawableRes
internal fun MealType.icon(): Int = when (this) {
    MealType.BREAKFAST -> AppIcons.mealBreakfast
    MealType.LUNCH -> AppIcons.mealLunch
    MealType.DINNER -> AppIcons.mealDinner
    MealType.SNACK -> AppIcons.mealSnack
    MealType.UNKNOWN -> AppIcons.mealUnknown
}

internal const val FOOD_SOURCE_MY_FOODS = "From My Foods"
internal const val FOOD_SOURCE_BARCODE = "From a barcode scan"

@Composable
internal fun FoodSourceIcon(entry: FoodEntry) {
    val (icon, spoken) = when (entry.source) {
        "my_food" -> AppIcons.savedFood to FOOD_SOURCE_MY_FOODS
        "barcode" -> AppIcons.packagedFood to FOOD_SOURCE_BARCODE
        else -> return
    }
    // LK-88: the icon carries meaning, so it is read.
    Icon(painterResource(icon), spoken, Modifier.size(16.dp), tint = LocalAhaarlyColors.current.muted)
}

@Composable
internal fun FoodInitialTile(name: String, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return
    val initial = trimmed.substring(0, trimmed.offsetByCodePoints(0, 1)).uppercase()
    // LK-56, IC-07: neutral, so a real photo is what stands out.
    Box(modifier.size(40.dp).background(colors.surfaceRaised, MaterialTheme.shapes.small)
        .clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(initial, color = colors.body, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

internal enum class ActivityStatus(@DrawableRes val icon: Int) {
    RUNNING(AppIcons.statusRunning),
    DONE(AppIcons.statusDone),
    FAILED(AppIcons.statusFailed),
    WAITING(AppIcons.statusWaiting),
}

@Composable
internal fun ActivityStatusLine(
    text: String,
    status: ActivityStatus,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
    live: Boolean = false,
    /** LR-18: false while the checklist's own rows show the progress. */
    indicator: Boolean = true,
) {
    val colors = LocalAhaarlyColors.current
    val tint = if (status == ActivityStatus.FAILED) colors.warning else colors.muted
    // LK-84: a status that appears or changes on its own is read once, politely.
    Row(if (live) modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite } else modifier,
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
        if (indicator) StateIcon(status, Modifier.size(16.dp)) { state ->
            val glyphTint = if (state == ActivityStatus.FAILED) colors.warning else colors.muted
            if (state == ActivityStatus.RUNNING) ActivityProgress(Modifier.size(16.dp), glyphTint)
            else Icon(painterResource(state.icon), null, Modifier.size(16.dp), tint = glyphTint)
        }
        Text(text, color = tint, style = style)
    }
}

@Composable
internal fun ActivityProgress(
    modifier: Modifier = Modifier,
    tint: Color = LocalAhaarlyColors.current.muted,
) {
    val rotation = if (appMotionEnabled()) {
        val angle by rememberInfiniteTransition(label = "Activity progress").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.linear(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SPINNER)),
        label = "Rotation",
        )
        angle
    } else 0f
    Icon(painterResource(ActivityStatus.RUNNING.icon), null,
        modifier.size(24.dp).graphicsLayer { rotationZ = rotation }
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        tint = tint)
}

/** LK-19a: stable target, accessible progress and reduced-motion-aware refresh. */
@Composable
internal fun RefreshActionIcon(label: String, busyLabel: String, running: Boolean,
    enabled: Boolean = true, tint: Color = LocalAhaarlyColors.current.accent, onClick: () -> Unit) {
    if (running) Box(Modifier.size(48.dp).semantics {
        contentDescription = busyLabel
        liveRegion = LiveRegionMode.Polite
    }, contentAlignment = Alignment.Center) {
        ActivityProgress(Modifier.size(24.dp), tint)
    } else TooltipIconButton(AppIcons.refresh, label, tint = tint, enabled = enabled, onClick = onClick)
}

/** Only explicit refresh feedback is held; never repeat the underlying operation. */
internal fun refreshProgressRemainingMillis(elapsedMillis: Long): Long =
    (600L - elapsedMillis.coerceAtLeast(0L)).coerceAtLeast(0L)
