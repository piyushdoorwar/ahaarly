package com.piyushdoorwar.ahaarly.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.R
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
fun HeaderIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit) = HeaderIcon(icon, label, Modifier, onClick)

@Composable
fun HeaderIcon(@DrawableRes icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    IconButton(onClick = onClick, modifier = modifier.size(48.dp).semantics { contentDescription = label }) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(23.dp), tint = colors.ink)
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
