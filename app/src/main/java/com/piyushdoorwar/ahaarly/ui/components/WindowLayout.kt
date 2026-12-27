package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.look.WindowShape

/** NV-17: the shape of the app's window. A sheet or dialog has a window of its own, so it reads this. */
internal val LocalWindowShape = compositionLocalOf { WindowShape() }

@Composable
internal fun currentWindowShape(): WindowShape {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { WindowShape.of(size.width.toDp().value, size.height.toDp().value) }
}

/** NV-17: in a short window the keyboard takes the totals strip's and the tab bar's place. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun typingInShortWindow(): Boolean = LocalWindowShape.current.short && WindowInsets.isImeVisible

/** NV-17: dialogs built without Material's AlertDialog keep its largest width. */
internal fun Modifier.dialogWidth(): Modifier = widthIn(max = WindowShape.DIALOG_WIDTH.dp)
