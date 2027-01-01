package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

/** CG-14, PT-15: rows of name and value in one bordered card, then the footnotes. One focusable item per line. */
@Composable
private fun GoalLines(lines: List<GoalLine>, estimate: String?, modifier: Modifier) {
    val colors = LocalAhaarlyColors.current
    val (rows, footnotes) = lines.partition { it.value != null }
    fun spoken(line: GoalLine) = Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = (listOf(line.spoken) + line.details.map { it.replace("%", " percent") }).joinToString(". ")
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surface,
            border = BorderStroke(1.dp, colors.border)) {
            Column(Modifier.padding(horizontal = AhaarlySpacing.l)) {
                rows.forEachIndexed { index, line ->
                    if (index > 0) HorizontalDivider(color = colors.border)
                    Column(spoken(line).padding(vertical = AhaarlySpacing.m),
                        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                            Text(line.label, Modifier.weight(1f), color = colors.ink, style = MaterialTheme.typography.bodyMedium)
                            Text(line.value.orEmpty(), color = colors.ink, fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        (listOfNotNull(line.note) + line.details).forEach { detail ->
                            Text(detail, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        footnotes.forEach { line ->
            Column(spoken(line)) {
                (listOf(line.text) + line.details).forEach {
                    Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        estimate?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
    }
}
