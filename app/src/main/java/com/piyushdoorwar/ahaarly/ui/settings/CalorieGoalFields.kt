package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import com.piyushdoorwar.ahaarly.core.goal.BodyField
import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.AutomaticProtein
import com.piyushdoorwar.ahaarly.core.goal.GoalOutcome
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
import com.piyushdoorwar.ahaarly.core.goal.ProteinOutcome
import com.piyushdoorwar.ahaarly.ui.components.ProteinBreakdown
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow
import com.piyushdoorwar.ahaarly.ui.components.CalorieGoalBreakdown
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** CG-16a: a weight or height typed with at most one decimal, with either decimal mark; null when not a number. */
internal fun parseMeasure(text: String): Double? = BodyField.parse(text)

/** CG-16a, LK-27: the reason a Profile weight cannot be saved; blank is fine. */
internal fun weightIssue(text: String): String? =
    if (text.isBlank() || CalorieGoal.validWeight(parseMeasure(text))) null
    else "Enter a weight between 30 and 250 kg, with at most one decimal"

/** CG-16a, LK-27: the reason a Profile height cannot be saved; blank is fine. */
internal fun heightIssue(text: String): String? =
    if (text.isBlank() || CalorieGoal.validHeight(parseMeasure(text))) null
    else "Enter a height between 120 and 230 cm, with at most one decimal"

/** CG-16a: a stored weight or height as field text, `75` or `75.4`. */
internal fun measureText(value: Double): String = BodyField.measureText(value)

/** CG-11: Automatic or Fixed, two 48dp options; the selected one is announced by TalkBack. */
@Composable
internal fun CalorieModeControl(mode: String, enabled: Boolean, name: String? = null, onSelect: (String) -> Unit) {
    val options = listOf(CalorieGoal.AUTOMATIC to "Automatic", CalorieGoal.FIXED to "Fixed")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().semantics {
        if (name != null) contentDescription = "$name: Automatic or Fixed"
    }) {
        options.forEachIndexed { index, (key, label) ->
            SegmentedButton(
                selected = mode == key, onClick = { onSelect(key) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                enabled = enabled, modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(label) }
        }
    }
}

private const val CONNECT_DETAIL =
    "Reads your weight, height, steps and active calories on this phone to work out your goal."

/**
 * PT-14: today's automatic protein target for the values on screen, or one row per missing input, the strength
 * row while unanswered, and a Connect row unless the calorie section already shows it.
 */
@Composable
internal fun AutomaticProteinSection(
    outcome: ProteinOutcome?, strengthAnswered: Boolean, enabled: Boolean, showConnect: Boolean,
    onAddDetail: () -> Unit, onConnect: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        when (outcome) {
            null -> Text("Working out today's protein target…", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            is ProteinOutcome.Ready -> ProteinSummary(outcome.target)
            is ProteinOutcome.Unavailable -> {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                    outcome.ageMessage?.let { AppNavigationRow(it, onAddDetail, icon = AppIcons.person, enabled = enabled) }
                    outcome.missing.forEach { missing ->
                        AppNavigationRow(missing.row, onAddDetail, icon = AppIcons.person, enabled = enabled)
                    }
                }
                Text(ProteinGoal.ESTIMATE_TEXT, color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!strengthAnswered) AppNavigationRow(ProteinGoal.ADD_STRENGTH_ROW, onAddDetail, icon = AppIcons.person, enabled = enabled)
        if (showConnect) AppNavigationRow("Connect Health Connect", onConnect, detail = CONNECT_DETAIL,
            icon = AppIcons.link, enabled = enabled)
    }
}

/** PT-14: the target first, the range when there is one, and the working behind one info button. */
@Composable
internal fun ProteinSummary(target: AutomaticProtein) {
    val colors = LocalAhaarlyColors.current
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.primaryTint) {
            Column(Modifier.padding(AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                Text(ProteinGoal.SUMMARY_LABEL, color = colors.muted, style = MaterialTheme.typography.labelMedium)
                Text("${target.grams} g", Modifier.semantics { contentDescription = "${target.grams} grams" },
                    color = colors.accent, style = MaterialTheme.typography.headlineMedium)
                ProteinGoal.rangeText(target)?.let { range ->
                    Text(range, Modifier.semantics { contentDescription = ProteinGoal.spoken(range) },
                        color = colors.body, style = MaterialTheme.typography.bodyMedium)
                }
                Text(ProteinGoal.SUMMARY_SUPPORT, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open = !open }
            .semantics {
                contentDescription = ProteinGoal.HOW_DESCRIPTION
                stateDescription = if (open) "Expanded" else "Collapsed"
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Icon(painterResource(AppIcons.info), null, Modifier.size(20.dp), tint = colors.accent)
            Text(CalorieGoal.HOW_LABEL, Modifier.weight(1f).clearAndSetSemantics {}, color = colors.accent,
                style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp).rotate(if (open) 270f else 90f), tint = colors.muted)
        }
        if (open) ProteinBreakdown(target)
        else Text(ProteinGoal.SHORT_NOTE, color = colors.muted, style = MaterialTheme.typography.bodySmall)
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
                CalorieGoalSummary(outcome.goal)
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
            detail = CONNECT_DETAIL,
            icon = AppIcons.link, enabled = enabled)
    }
}

/**
 * CG-13: the goal first, the working behind one info button. Collapsed each time Daily targets opens
 * (rememberSaveable: kept through rotation, gone once the page closes); open shows CG-14's lines and CG-15's wording in place of the short note.
 */
@Composable
internal fun CalorieGoalSummary(goal: com.piyushdoorwar.ahaarly.core.goal.AutomaticGoal) {
    val colors = LocalAhaarlyColors.current
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.primaryTint) {
            Column(Modifier.padding(AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                Text(CalorieGoal.SUMMARY_LABEL, color = colors.muted, style = MaterialTheme.typography.labelMedium)
                Text(CalorieGoal.summaryNumber(goal), color = colors.accent, style = MaterialTheme.typography.headlineMedium)
                Text(CalorieGoal.SUMMARY_SUPPORT, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open = !open }
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Icon(painterResource(AppIcons.info), null, Modifier.size(20.dp), tint = colors.accent)
            Text(CalorieGoal.HOW_LABEL, Modifier.weight(1f), color = colors.accent, style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp).rotate(if (open) 270f else 90f), tint = colors.muted)
        }
        if (open) {
            CalorieGoalBreakdown(goal)
        } else {
            Text(CalorieGoal.SHORT_NOTE, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
