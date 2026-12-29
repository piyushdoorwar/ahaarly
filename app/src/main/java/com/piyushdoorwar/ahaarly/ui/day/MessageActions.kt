package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import android.content.Intent
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.util.Date

/** Spec 14: a long press on a message opens Copy and Share; a tap does nothing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MessageWithActions(
    at: Long, text: String?, modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    showTime: Boolean = true,
    onReport: (() -> Unit)? = null,
    /** FU-07: my own messages only; null while a reply runs. */
    onEdit: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var sheet by remember { mutableStateOf(false) }
    val opener = remember { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    modalFocus.RestoreWhenClosed(sheet)
    val haptics = LocalHapticFeedback.current
    val press = if (text.isNullOrBlank() && onReport == null && onEdit == null) Modifier else Modifier.focusRequester(opener).combinedClickable(
        interactionSource = remember { MutableInteractionSource() }, indication = null,
        onLongClickLabel = "Message options",
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            modalFocus.capture(opener)
            sheet = true
        },
        onClick = {},
    )
    Column(modifier.then(press), horizontalAlignment = horizontalAlignment) {
        content()
        if (showTime) MessageMeta(at)
    }
    if (sheet) MessageActionSheet(text.orEmpty(), onReport, onEdit) { sheet = false }
}

@Composable
internal fun MessageMeta(at: Long) {
    MessageTime(at, Modifier.padding(top = AhaarlySpacing.xs))
}

/** The message's sent time in the device's time format (spec 14 timestamps). */
@Composable
internal fun MessageTime(at: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    Text(
        DateFormat.getTimeFormat(context).format(Date(at)), modifier,
        color = colors.muted, style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun MessageActionSheet(text: String, onReport: (() -> Unit)?, onEdit: (() -> Unit)?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    var copyFailed by remember(text) { mutableStateOf(false) }
    ActionSheet(onDismiss = onDismiss, title = "Message options") {
        Column(Modifier.fillMaxWidth()) {
            if (text.isNotBlank()) Text(
                text, Modifier.padding(horizontal = AhaarlySpacing.xl).padding(bottom = AhaarlySpacing.m),
                color = colors.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (text.isNotBlank()) SheetAction(AppIcons.copy, "Copy") {
                // minSdk 34: Android supplies its own successful clipboard confirmation.
                // Keep the sheet open on failure, so the user can retry.
                if (copyToClipboard(context, text)) onDismiss()
                else copyFailed = true
            }
            if (copyFailed) Text("Couldn't copy. Try again, or share the message instead.",
                Modifier.padding(horizontal = AhaarlySpacing.xl, vertical = AhaarlySpacing.xs), color = colors.danger,
                style = MaterialTheme.typography.bodySmall)
            if (text.isNotBlank()) SheetAction(AppIcons.share, "Share") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, null))
                onDismiss()
            }
            if (onEdit != null) SheetAction(AppIcons.edit, "Edit and send again") {
                onDismiss()
                onEdit()
            }
            if (onReport != null) SheetAction(AppIcons.info, "Report") {
                onDismiss()
                onReport()
            }
        }
    }
}

@Composable
private fun SheetAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    // LK-21: the shared ActionSheetRow, so this sheet matches every other action sheet.
    ActionSheetRow(label, icon = icon, onClick = onClick)
}
