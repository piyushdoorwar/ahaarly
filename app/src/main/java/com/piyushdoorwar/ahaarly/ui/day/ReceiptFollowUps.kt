package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing

/** FU-01: no more than three actions, all disabled during a reply or review. */
@Composable
internal fun ReceiptFollowUps(enabled: Boolean, onChange: (() -> Unit)?,
    onLogAgain: () -> Unit, onSave: (() -> Unit)? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        onChange?.let { AssistChip(enabled = enabled, onClick = it, label = { ChipLabel("Change...") }) }
        AssistChip(enabled = enabled, onClick = onLogAgain, label = { ChipLabel("Log again") })
        onSave?.let { AssistChip(enabled = enabled, onClick = it, label = { ChipLabel("Save to My Foods") }) }
    }
}
