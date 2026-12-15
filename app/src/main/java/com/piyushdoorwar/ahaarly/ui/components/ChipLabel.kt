package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** DESIGN.md: chips and tags set their text in labelMedium (12/16, 500). */
@Composable
internal fun ChipLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium)
}
