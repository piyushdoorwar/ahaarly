package com.piyushdoorwar.ahaarly.ui.foods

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.compareFood
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun FoodChangeSummary(saved: MyFood?, proposed: MyFood) {
    if (saved == null) return
    val changes = remember(saved, proposed) { compareFood(saved, proposed) }
    if (changes.fields.isEmpty()) return
    val colors = LocalAhaarlyColors.current
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text("Changes to saved food", style = MaterialTheme.typography.titleMedium)
            changes.fields.forEachIndexed { index, change ->
                if (index > 0) HorizontalDivider(color = colors.border)
                val description = when {
                    change.proposed == null -> "Saved value ${change.saved}. Removed."
                    change.saved == null -> "Added ${change.proposed}."
                    else -> "Saved value ${change.saved}. Proposed value ${change.proposed}."
                }
                Row(
                    Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${change.label}. $description" },
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                ) {
                    Text(change.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(buildAnnotatedString {
                        change.saved?.let { original ->
                            withStyle(SpanStyle(color = colors.muted, textDecoration = TextDecoration.LineThrough)) { append(original) }
                        }
                        when {
                            change.proposed == null -> append("  Removed")
                            change.saved == null -> append("Added  ")
                            else -> append("  →  ")
                        }
                        change.proposed?.let { value ->
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(value) }
                        }
                    }, Modifier.weight(1.5f),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (changes.checkServing) Text("Check the nutrient amounts for the new serving size.", color = colors.muted,
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}
