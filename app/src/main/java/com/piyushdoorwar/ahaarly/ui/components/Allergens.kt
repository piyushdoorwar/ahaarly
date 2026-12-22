package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.allergen.AllergenCheck
import com.piyushdoorwar.ahaarly.core.allergen.AllergenReport
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** AW-18: the allergies in effect, provided once so every surface follows a change at once. */
val LocalFoodPreferences = compositionLocalOf { FoodPreferences() }

/** AW-14, AW-17: one food's lines. TalkBack reads each with its food. */
@Composable
internal fun AllergenLines(report: AllergenReport, foodName: String, modifier: Modifier = Modifier) {
    if (report.lines.isEmpty()) return
    val colors = LocalAhaarlyColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        report.lines.forEach { line ->
            val color = if (line.warning) colors.warning else colors.muted
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = "${line.spokenPrefix}, ${foodName.ifBlank { "this food" }}: ${line.text}"
            }, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Icon(painterResource(if (line.warning) AppIcons.statusFailed else AppIcons.info), null,
                    Modifier.size(18.dp), tint = color)
                Text(line.text, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** AW-15: shown once where dishes had no match. */
@Composable
internal fun AllergenDishNote(modifier: Modifier = Modifier) {
    Text(AllergenCheck.DISH_NOTE, modifier, color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.bodySmall)
}

/** AW-16: above the review rows, announced once when the sheet opens. Save is never changed by it. */
@Composable
internal fun AllergenSummary(itemsWarned: Int) {
    val text = AllergenCheck.summary(itemsWarned) ?: return
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Icon(painterResource(AppIcons.statusFailed), null, Modifier.size(20.dp), tint = colors.warning)
        Text(text, color = colors.warning, style = MaterialTheme.typography.titleSmall)
    }
}
