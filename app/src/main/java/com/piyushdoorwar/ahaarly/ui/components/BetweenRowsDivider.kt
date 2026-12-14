package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** LK-34: a list owns only internal row boundaries, never a first or last edge. */
internal fun listRowDividerBefore(index: Int): Boolean = index > 0

/** Text-aligned inset for a leading icon/slot followed by a gap. */
internal fun listRowTextInset(leadingWidth: Dp, gap: Dp): Dp = leadingWidth + gap

@Composable
internal fun BetweenRowsDivider(index: Int, modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    if (listRowDividerBefore(index)) {
        HorizontalDivider(modifier.padding(start = startInset), thickness = 1.dp,
            color = LocalAhaarlyColors.current.border)
    }
}
