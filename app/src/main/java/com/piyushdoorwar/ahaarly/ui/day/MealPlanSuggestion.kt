package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import java.time.LocalDate

internal fun mealPlanSuggestionText(today: LocalDate, selected: LocalDate?, enabled: Boolean,
    dismissed: String?, projection: MealPlanProjection, hasLogged: Boolean): String? {
    val day = today.toString()
    if (!enabled || selected != today || dismissed == day || projection.active(day) != null ||
        projection.planningStarted(day)) return null
    return if (hasLogged) "Plan the rest of today" else "Plan today's meals"
}

@Composable
internal fun MealPlanSuggestion(text: String, onSend: () -> Unit, onDismiss: () -> Unit) {
    Row(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        AssistChip(onClick = onSend, label = { Text(text) })
        IconButton(onClick = onDismiss) { Icon(painterResource(AppIcons.close), contentDescription = "Dismiss meal plan suggestion") }
    }
}
