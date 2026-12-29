package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/**
 * LK-111: every segmented control. A `surfaceRaised` track with 16dp corners holds 12dp segments;
 * the selected one is a solid `primary` fill with `onPrimary` text in weight 600.
 */
@Composable
internal fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    role: Role = Role.Tab,
    enabled: Boolean = true,
    /** A check mark beside the selected label (UC-16). */
    check: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    outline: Color? = null,
    selectedBorder: Color? = null,
    optionModifier: (T) -> Modifier = { Modifier },
) {
    val colors = LocalAhaarlyColors.current
    val track = MaterialTheme.shapes.large
    val segment = MaterialTheme.shapes.medium
    Row(
        modifier.fillMaxWidth().clip(track).background(colors.surfaceRaised)
            .then(if (outline != null) Modifier.border(1.dp, outline, track) else Modifier)
            .padding(AhaarlySpacing.xs).height(IntrinsicSize.Min).semantics { selectableGroup() },
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs),
    ) {
        options.forEach { option ->
            val chosen = option == selected
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val content = if (chosen) colors.onPrimary else colors.muted
            // A focus ring in the accent would not show on the primary fill.
            val ring = when {
                focused -> if (chosen) colors.onPrimary else colors.accent
                chosen -> selectedBorder
                else -> null
            }
            Row(
                optionModifier(option).weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(segment)
                    .then(if (chosen) Modifier.background(colors.primary) else Modifier)
                    .then(if (ring != null) Modifier.border(if (focused) 2.dp else 1.5.dp, ring, segment) else Modifier)
                    .selectable(chosen, enabled = enabled, role = role, interactionSource = interaction,
                        indication = LocalIndication.current, onClick = { onSelect(option) })
                    .alpha(if (enabled) 1f else .48f)
                    .padding(horizontal = AhaarlySpacing.s, vertical = AhaarlySpacing.s),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (check && chosen) Icon(painterResource(AppIcons.check), null, Modifier.size(18.dp), tint = content)
                Text(label(option), color = content, style = textStyle,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center)
            }
        }
    }
}
