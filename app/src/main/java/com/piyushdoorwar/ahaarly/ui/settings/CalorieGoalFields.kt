package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.GoalOutcome
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow
import com.piyushdoorwar.ahaarly.ui.components.CalorieGoalBreakdown
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.math.BigDecimal

/** CG-16a: a weight or height typed with at most one decimal, with either decimal mark; null when not a number. */
internal fun parseMeasure(text: String): Double? =
    text.trim().replace(',', '.').takeIf { it.matches(Regex("[0-9]{1,3}(\\.[0-9])?")) }?.toDouble()

/** CG-16a, LK-27: the reason a Profile weight cannot be saved; blank is fine. */
internal fun weightIssue(text: String): String? =
    if (text.isBlank() || CalorieGoal.validWeight(parseMeasure(text))) null
    else "Enter a weight between 30 and 250 kg, with at most one decimal"

/** CG-16a, LK-27: the reason a Profile height cannot be saved; blank is fine. */
internal fun heightIssue(text: String): String? =
    if (text.isBlank() || CalorieGoal.validHeight(parseMeasure(text))) null
    else "Enter a height between 120 and 230 cm, with at most one decimal"

/** CG-16a: a stored weight or height as field text, `75` or `75.4`. */
internal fun measureText(value: Double): String =
    BigDecimal.valueOf(value).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().let {
        if (it.scale() < 0) it.setScale(0) else it
    }.toPlainString()

/** CG-11: Automatic or Fixed, two 48dp options; the selected one is announced by TalkBack. */
@Composable
internal fun CalorieModeControl(mode: String, enabled: Boolean, onSelect: (String) -> Unit) {
    val options = listOf(CalorieGoal.AUTOMATIC to "Automatic", CalorieGoal.FIXED to "Fixed")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (key, label) ->
            SegmentedButton(
                selected = mode == key, onClick = { onSelect(key) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                enabled = enabled, modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(label) }
        }
    }
}

/**
 * CG-13: today's automatic goal for the values on screen, or one row per missing input, and a Connect row
 * when a Health Connect read the goal uses is not granted (CG-17).
 */
@Composable
internal fun AutomaticGoalSection(
    outcome: GoalOutcome?, enabled: Boolean, missingPermissions: Boolean,
    onAddDetail: () -> Unit, onConnect: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        when (outcome) {
            null -> Text("Working out today's goal…", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            is GoalOutcome.Ready -> {
                Text(CalorieGoal.todayText(outcome.goal), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                CalorieGoalBreakdown(outcome.goal)
            }
            is GoalOutcome.Unavailable -> {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                    outcome.ageIssue?.let { AppNavigationRow(it.message, onAddDetail, icon = AppIcons.person, enabled = enabled) }
                    outcome.missing.forEach { missing ->
                        AppNavigationRow(missing.row, onAddDetail, icon = AppIcons.person, enabled = enabled)
                    }
                }
                Text(CalorieGoal.ESTIMATE_TEXT, color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (missingPermissions) AppNavigationRow("Connect Health Connect", onConnect,
            detail = "Reads your weight, height, steps and active calories on this phone to work out your goal.",
            icon = AppIcons.link, enabled = enabled)
    }
}
