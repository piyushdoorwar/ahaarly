package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.FinishedStep
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.chat.groupFinishedSteps
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.TURN_STEPS
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.serialization.json.Json

@Composable
internal fun FinishedSteps(actions: List<ChatActionRow>) {
    val lookups = actions.firstOrNull { it.type == TURN_STEPS }?.let { row ->
        runCatching { Json.decodeFromString<List<FinishedStep>>(row.payload) }.getOrNull()
    }.orEmpty()
    val steps = lookups + actions.mapNotNull { action ->
        when {
            action.type == "open_screen" && action.state == "shown" -> FinishedStep("open_screen")
            action.type == "show_log" && action.state == "shown" -> FinishedStep("show_log")
            action.type.startsWith("copy_") && action.state == "confirmed" -> FinishedStep("copy")
            else -> null
        }
    }
    if (steps.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = LocalAhaarlyColors.current
    val feature = if (steps.all(FinishedStep::failed)) ActivityStatus.FAILED else ActivityStatus.DONE
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        // LK-10: the row is only as tall as its text; Compose still gives a clickable a 48dp touch target.
        Row(Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide steps" else "Show steps") { expanded = !expanded }
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(feature.icon), null, Modifier.size(16.dp), tint = if (feature == ActivityStatus.FAILED) colors.warning else colors.muted)
            val text = groupFinishedSteps(steps).entries.joinToString(", ") { (step, count) -> step.label(count) }
            Text(text, Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val duration = receiptMotionDuration(appMotionEnabled())
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(duration), expandFrom = Alignment.Top) +
                fadeIn(animationSpec = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(duration)),
            exit = shrinkVertically(animationSpec = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(duration), shrinkTowards = Alignment.Top) +
                fadeOut(animationSpec = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.exit(duration)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                steps.forEach { step ->
                    ActivityStatusLine(step.label(1), if (step.failed) ActivityStatus.FAILED else ActivityStatus.DONE,
                        modifier = Modifier.padding(start = AhaarlySpacing.m))
                }
            }
        }
    }
}

private fun FinishedStep.label(count: Int): String {
    val label = when (kind) {
        Lookups.SEARCH_MY_FOODS -> "Checked your saved foods"
        Lookups.SEARCH_CATALOG -> "Checked the Ahaarly catalog"
        Lookups.FOOD_LOG -> "Read your food log"
        Lookups.HEALTH_DATA -> "Read your activity"
        Lookups.WEEK_DIGEST -> "Read your weekly nutrition"
        "open_screen" -> "Opened a screen"
        "show_log" -> "Showed your food log"
        "copy" -> "Copied to clipboard"
        else -> "Checked the details"
    }
    return label + (if (failed) " (not done)" else "") + if (count > 1) " ×$count" else ""
}
