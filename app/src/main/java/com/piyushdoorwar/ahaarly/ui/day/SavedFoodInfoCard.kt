package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.savedFoodValues
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** SK-62: card values come only from the stored snapshot. Follow-ups use the current ref. */
@Composable
internal fun SavedFoodInfoCard(snapshot: MyFood?, current: FoodReference?, enabled: Boolean,
    onLogPortion: (String) -> Unit, onEdit: (FoodReference) -> Unit) {
    val colors = LocalAhaarlyColors.current
    if (snapshot == null) {
        Text("Saved food details are unavailable.", color = colors.muted)
        return
    }
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.border), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FoodInitialTile(snapshot.name.orEmpty())
                Column {
                    Text(snapshot.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    val product = listOfNotNull(snapshot.brand, snapshot.size).filter(String::isNotBlank).joinToString(" · ")
                    if (product.isNotBlank()) Text(product, color = colors.muted)
                    Text("Per " + snapshot.serving, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            savedFoodValues(snapshot).forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, modifier = Modifier.weight(1f), color = colors.body)
                    Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                }
            }
            if (current == null) Text("Saved food unavailable for follow-up.", color = colors.muted)
            else {
                if (current.food != snapshot) Text("Values shown when this card was created. Follow-ups use the current saved food.",
                    style = MaterialTheme.typography.bodySmall, color = colors.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(enabled = enabled, onClick = {
                        onLogPortion(current.food.claudeServing + " " + current.food.name.orEmpty())
                    }, label = { Text("Log a portion") })
                    AssistChip(enabled = enabled, onClick = { onEdit(current) }, label = { Text("Edit") })
                }
            }
        }
    }
}
