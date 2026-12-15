package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.packagedSave
import com.piyushdoorwar.ahaarly.data.db.packagedSaveId
import com.piyushdoorwar.ahaarly.data.db.packagedShareId
import com.piyushdoorwar.ahaarly.ui.components.SaveFeedbackEvent
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

internal data class PackagedReceiptRow(
    val entry: FoodEntry, val capture: PackagedSave, val state: String,
    val title: String, val shareStatus: String?,
)

internal fun packagedReceiptTitle(state: String, linked: Boolean): String? = when (state) {
    "created" -> "Saved to My Foods"
    "matched" -> "Already in My Foods"
    "different" -> "Update saved food"
    "ready" -> if (!linked) "Save to My Foods?" else null
    "ambiguous" -> "Saved food match needs review"
    else -> null
}

internal fun catalogReceiptStatus(state: String?): String? = when (state) {
    "shared" -> "Shared with Ahaarly"
    "queued", "ready" -> "Catalog sharing queued"
    "already_listed" -> "Already in the Ahaarly catalog"
    else -> null
}

/** OC-01/PK-08..10/18: project only visible outcomes, with one key per logged product. */
internal fun packagedReceiptRows(entries: List<FoodEntry>, actions: List<ChatActionRow>): List<PackagedReceiptRow> {
    val byId = actions.associateBy(ChatActionRow::id)
    return entries.distinctBy(FoodEntry::id).mapNotNull { entry ->
        val marker = byId[packagedSaveId(entry.id)] ?: return@mapNotNull null
        val capture = marker.packagedSave() ?: return@mapNotNull null
        val title = packagedReceiptTitle(marker.state, entry.my_food_id != null)
        val share = catalogReceiptStatus(byId[packagedShareId(entry.id)]?.state)
        PackagedReceiptRow(entry, capture, marker.state, title ?: share ?: return@mapNotNull null, share)
    }
}

@Composable
internal fun PackagedOutcomeRow(product: PackagedReceiptRow, enabled: Boolean, hasSavedFood: Boolean,
    saveFeedback: SaveFeedbackEvent?, onView: () -> Unit, onUndo: () -> Unit, onUpdate: () -> Unit,
    onSave: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val state = product.state
    val completed = state == "created"
    OutcomeRow(AppIcons.savedFood, product.title, completed = state == "matched",
        savedLocally = completed, saveFeedback = saveFeedback.takeIf { completed }) {
        OutcomeItem(product.capture.food.label.ifBlank { product.entry.name })
        FoodLabelInsights(product.capture.food, capture = true, compact = true)
        if (state == "ready" && product.entry.my_food_id == null) {
            val gaps = product.capture.missing.joinToString(", ") { it.replace("per_100.", "").replace('_', ' ') }
            Text(if (gaps.isBlank()) "Product details ready to save" else "To save it, add: $gaps",
                color = colors.muted, style = MaterialTheme.typography.labelMedium)
        }
        if (state == "ambiguous") Text("Several saved foods match; review them in My Foods",
            color = colors.muted, style = MaterialTheme.typography.labelMedium)
        product.shareStatus?.takeIf { it != product.title }?.let {
            Text(it, color = colors.muted, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (state == "created" || state == "matched" && hasSavedFood ||
        state == "different" && hasSavedFood || state == "ready" && product.entry.my_food_id == null) {
        FlowRow(Modifier.padding(start = AhaarlySpacing.xxl), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            if (state in setOf("created", "matched") && hasSavedFood)
                AssistChip(enabled = enabled, onClick = onView, label = { ChipLabel("View") })
            if (state == "created") AssistChip(enabled = enabled, onClick = onUndo, label = { ChipLabel("Undo") })
            if (state == "different") AssistChip(enabled = enabled, onClick = onUpdate, label = { ChipLabel("Update saved food") })
            if (state == "ready") AssistChip(enabled = enabled, onClick = onSave, label = { ChipLabel("Save to My Foods") })
        }
    }
}
