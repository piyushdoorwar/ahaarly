package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/**
 * UC-30: the one dialog. [title] is the question, [text] says what happens in a sentence or two, the
 * safe answer is on the left and the act on the right, both text buttons. Keyboard focus starts on the
 * safe answer (LK-21); outside tap, Back and Escape are that answer too, so the caller ignores
 * [onDismissRequest] while the act runs. A form or a list belongs in a [FormSheet] (UC-25).
 */
@Composable
internal fun AskDialog(
    onDismissRequest: () -> Unit, title: @Composable () -> Unit, confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier, text: (@Composable () -> Unit)? = null, dismissButton: (@Composable () -> Unit)? = null,
) {
    val colors = LocalAhaarlyColors.current
    AlertDialog(
        onDismissRequest = onDismissRequest, modifier = modifier.modalEscape(onDismissRequest), title = title, text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton?.let { cancel ->
            { Box(Modifier.focusRequester(rememberModalEntryFocus()).focusGroup()) { cancel() } }
        },
        containerColor = colors.surface, titleContentColor = colors.ink, textContentColor = colors.ink,
    )
}
