package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.launch

/**
 * UC-25: a list to pick from, or a form of up to four fields. The actions are pinned and stay above
 * the keyboard; what is between them and the title scrolls, unless [ownScroll] says it does so itself.
 * When the caller ignores [onDismissRequest], as it does while work runs, the sheet comes back up.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormSheet(
    onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit, confirmButton: (@Composable () -> Unit)? = null,
    ownScroll: Boolean = false,
) {
    val colors = LocalAhaarlyColors.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = {
        onDismissRequest()
        scope.launch { sheet.expand() }
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = colors.surface, contentColor = colors.ink) {
        Column(Modifier.fillMaxWidth().modalEscape(onDismissRequest).focusRequester(rememberModalEntryFocus()).focusGroup()
            .navigationBarsPadding().imePadding().padding(horizontal = AhaarlySpacing.l).padding(bottom = AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
            Box(Modifier.fillMaxWidth().weight(1f, fill = false).then(if (ownScroll) Modifier else Modifier.verticalScroll(rememberScrollState()))) {
                text()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                dismissButton()
                confirmButton?.let { Box(Modifier.weight(1f), propagateMinConstraints = true) { it() } }
            }
            MessageInSheet()
        }
    }
}

/** UC-25: the full-height sheet for a form longer than four fields. [close] may ask first, so it never slides away by itself. */
@Composable
internal fun FullHeightSheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = AhaarlySpacing.s), contentAlignment = Alignment.BottomCenter) {
            Surface(Modifier.widthIn(max = 640.dp).fillMaxSize(), color = colors.surface, contentColor = colors.ink,
                shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))) {
                Column(Modifier.fillMaxSize().modalEscape(close).navigationBarsPadding().imePadding()
                    .padding(start = AhaarlySpacing.s, end = AhaarlySpacing.s, top = AhaarlySpacing.s, bottom = AhaarlySpacing.l),
                    verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), content = content)
            }
        }
    }
}
