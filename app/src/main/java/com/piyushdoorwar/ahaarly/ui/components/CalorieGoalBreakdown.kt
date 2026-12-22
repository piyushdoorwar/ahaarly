package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.piyushdoorwar.ahaarly.core.goal.AutomaticGoal
import com.piyushdoorwar.ahaarly.core.goal.AutomaticProtein
import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.GoalLine
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.ZoneId

/**
 * CG-14, CG-15: the breakdown of an automatic calorie goal, the same on Daily targets and the Dashboard sheet.
 * Daily targets shows the estimate wording itself (CG-13), so it passes showEstimate = false.
 * Each line is one focusable item with its signs read as words; the estimate wording follows as its own item.
 */
@Composable
internal fun CalorieGoalBreakdown(goal: AutomaticGoal, modifier: Modifier = Modifier, showEstimate: Boolean = true) {
    val lines = remember(goal) { CalorieGoal.breakdown(goal, ZoneId.systemDefault()) }
    GoalLines(lines, CalorieGoal.ESTIMATE_TEXT.takeIf { showEstimate }, modifier)
}

/** PT-15, PT-16: the protein target's working, in the same form. */
@Composable
internal fun ProteinBreakdown(target: AutomaticProtein, modifier: Modifier = Modifier, showEstimate: Boolean = true) {
    val lines = remember(target) { ProteinGoal.breakdown(target, ZoneId.systemDefault()) }
    GoalLines(lines, ProteinGoal.ESTIMATE_TEXT.takeIf { showEstimate }, modifier)
}

/** One focusable item per line; a line with a number of its own is set larger. */
@Composable
private fun GoalLines(lines: List<GoalLine>, estimate: String?, modifier: Modifier) {
    val colors = LocalAhaarlyColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        lines.forEach { line ->
            Column(Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = (listOf(line.spoken) + line.details).joinToString(". ")
            }) {
                Text(line.text, color = if (line.kcal != null) colors.ink else colors.muted,
                    style = if (line.kcal != null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium)
                line.details.forEach { detail ->
                    Text(detail, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        estimate?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
    }
}
