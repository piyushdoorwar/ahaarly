package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyColors
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** LK-35: field-only borders; do not raise the global Material outline role. */
internal data class FieldBorderPalette(
    val resting: Color,
    val focused: Color,
    val invalid: Color,
    val disabled: Color,
)

internal fun fieldBorderPalette(colors: AhaarlyColors) =
    FieldBorderPalette(colors.fieldBorder, colors.accent, colors.danger, colors.border)

@Composable
internal fun ahaarlyOutlinedFieldColors() =
    fieldBorderPalette(LocalAhaarlyColors.current).let { borders ->
        OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = borders.resting,
            focusedBorderColor = borders.focused,
            errorBorderColor = borders.invalid,
            disabledBorderColor = borders.disabled,
        )
    }
