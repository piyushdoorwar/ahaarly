package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActionSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    /** NV-17: true when [content] has a scrolling list of its own; otherwise the sheet scrolls it. */
    ownScroll: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = colors.surface,
        contentColor = colors.ink,
    ) {
        val entry = if (title == null) rememberModalEntryFocus() else null
        val focus = if (entry != null) Modifier.focusRequester(entry).focusGroup() else Modifier
        Column(Modifier.fillMaxWidth().modalEscape(onDismiss).then(focus)
            .navigationBarsPadding().padding(bottom = AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            if (title != null) {
                Column(Modifier.padding(horizontal = AhaarlySpacing.l)) { DialogHeader(title, onDismiss) }
            }
            if (ownScroll) content()
            else Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), content = content)
            MessageInSheet()
        }
    }
}

@Composable
internal fun ActionSheetRow(
    title: String, detail: String? = null, enabled: Boolean = true, danger: Boolean = false,
    @DrawableRes icon: Int? = null, modifier: Modifier = Modifier, horizontalInset: Dp = AhaarlySpacing.l,
    onClick: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val tint = when {
        !enabled -> colors.muted
        danger -> colors.danger
        else -> colors.ink
    }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val focusOutline = if (enabled && focused) Modifier.border(2.dp, colors.accent, MaterialTheme.shapes.medium) else Modifier
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).pressFeel(interactions, enabled).then(focusOutline)
            .clickable(interactionSource = interactions, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalInset, vertical = AhaarlySpacing.s),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(20.dp), tint = tint)
        CompactInfoGroup(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = tint)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}
