package com.piyushdoorwar.ahaarly.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

val ScreenContentWidth = 640.dp

@Composable
fun AppMark(size: Dp, filled: Boolean) {
    val colors = LocalAhaarlyColors.current
    Surface(
        modifier = Modifier.size(size),
        shape = MaterialTheme.shapes.large,
        color = if (filled) colors.primary else colors.primaryTint,
        contentColor = if (filled) colors.onPrimary else colors.accent,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // The adaptive launcher vector includes a safe zone around the bowl.
            Icon(
                painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.requiredSize(size * 1.3f),
            )
        }
    }
}

@Composable
fun HeaderIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit) = HeaderIcon(icon, label, Modifier, onClick = onClick)

@Composable
fun HeaderIcon(
    @DrawableRes icon: Int, label: String, modifier: Modifier, tint: Color? = null, enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.size(48.dp).semantics { contentDescription = label }) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(23.dp),
            tint = if (enabled) tint ?: colors.ink else colors.muted)
    }
}

/** DESIGN.md dialog header: close X and title on the left, icon actions on the right. */
@Composable
fun DialogHeader(title: String, onClose: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HeaderIcon(AppIcons.close, "Close", onClose)
        Text(title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2)
        actions()
    }
}

@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            disabledContainerColor = colors.surfaceRaised,
            disabledContentColor = colors.muted,
        ),
        shape = MaterialTheme.shapes.medium,
        content = content,
    )
}
