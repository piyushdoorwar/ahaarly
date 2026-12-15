package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.chat.savedFoodValues
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

/** SK-62 and OC-01: use the stored snapshot in the shared outcome surface. */
@Composable
internal fun SavedFoodInfoCard(snapshot: MyFood?, current: FoodReference?) {
    val colors = LocalAhaarlyColors.current
    OutcomeRow(AppIcons.savedFood, snapshot?.name.orEmpty().ifBlank { "Saved food" }) {
        if (snapshot == null) Text("Saved food details are unavailable.", color = colors.muted)
        else {
            val product = listOfNotNull(snapshot.brand, snapshot.size).filter(String::isNotBlank).joinToString(" · ")
            if (product.isNotBlank()) OutcomeItem(product)
            Text("Per " + snapshot.serving, color = colors.muted, style = MaterialTheme.typography.bodySmall)
            savedFoodValues(snapshot).forEach { (label, value) -> OutcomeItem(label, value) }
            if (current == null) Text("Saved food unavailable for follow-up.", color = colors.muted)
            else if (current.food != snapshot) Text("Values shown when this card was created. Follow-ups use the current saved food.",
                style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
    }
}

@Composable
internal fun SavedFoodInfoFollowUps(current: FoodReference?, enabled: Boolean,
    onLogPortion: (String) -> Unit, onEdit: (FoodReference) -> Unit) {
    if (current == null) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        AssistChip(enabled = enabled, onClick = { onLogPortion(current.food.claudeServing + " " + current.food.label) },
            label = { ChipLabel("Log a portion") })
        AssistChip(enabled = enabled, onClick = { onEdit(current) }, label = { ChipLabel("Edit") })
    }
}
