package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** DX-04: an editor's title, with the one bin that takes away what it edits. [removes] names the thing aloud. */
@Composable
internal fun EditorTitle(
    title: String, removes: String?, onRemove: (() -> Unit)?, modifier: Modifier = Modifier,
    enabled: Boolean = true, disabledReason: String? = null, style: TextStyle = MaterialTheme.typography.headlineSmall,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = style)
        if (removes != null && onRemove != null) TooltipIconButton(AppIcons.delete, "Remove $removes", LocalAhaarlyColors.current.danger,
            enabled, Modifier.semantics { if (!enabled) disabledReason?.let { stateDescription = it } }, onClick = onRemove)
    }
}
