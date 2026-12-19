package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing

/**
 * FU-01: no more than three actions, all disabled during a reply or review.
 * FU-06: when [time] is given, the turn's sent time starts the row instead of a line of its own.
 */
@Composable
internal fun ReceiptFollowUps(enabled: Boolean, onChange: (() -> Unit)?,
    onLogAgain: () -> Unit, onSave: (() -> Unit)? = null, time: Long? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), itemVerticalAlignment = Alignment.CenterVertically) {
        time?.let { MessageTime(it) }
        onChange?.let { AssistChip(enabled = enabled, onClick = it, label = { ChipLabel("Change...") }) }
        AssistChip(enabled = enabled, onClick = onLogAgain, label = { ChipLabel("Log again") })
        onSave?.let { AssistChip(enabled = enabled, onClick = it, label = { ChipLabel("Save to My Foods") }) }
    }
}

/**
 * FU-06: the turn-level follow-up row shows only once the outcome card is a receipt with
 * logged food or a standalone drink, so the separate time line is skipped exactly then.
 */
internal fun followUpsCarryTime(hasReceipt: Boolean, loggedFoods: Int, standaloneDrinks: Int, showsMealPlan: Boolean): Boolean =
    hasReceipt && !showsMealPlan && (loggedFoods > 0 || standaloneDrinks > 0)
