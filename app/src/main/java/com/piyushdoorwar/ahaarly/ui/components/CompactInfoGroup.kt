package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** LK-51: related lines share natural line height; the owning layout spaces separate blocks. */
@Composable
internal fun CompactInfoGroup(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier, horizontalAlignment = horizontalAlignment, content = content)
}
