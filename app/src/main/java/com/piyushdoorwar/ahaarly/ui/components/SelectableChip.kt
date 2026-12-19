package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/**
 * UC-16: a selected chip is marked by a check mark and a stronger accent border as well as the
 * tint, so the state does not depend on colour alone. Every chip in the app goes through this.
 */
@Composable
internal fun AhaarlyFilterChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = LocalAhaarlyColors.current
    FilterChip(
        selected = selected, onClick = onClick, label = label, modifier = modifier, enabled = enabled,
        // A chip that carries its own icon (a meal type) keeps it; the check is for plain selected chips.
        leadingIcon = if (selected && leadingIcon == null) ({
            Icon(painterResource(AppIcons.check), contentDescription = null, Modifier.size(FilterChipDefaults.IconSize))
        }) else leadingIcon,
        border = FilterChipDefaults.filterChipBorder(enabled = enabled, selected = selected,
            selectedBorderColor = colors.accent, selectedBorderWidth = 1.5.dp),
    )
}
