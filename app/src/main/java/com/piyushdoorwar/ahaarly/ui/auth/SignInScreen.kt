package com.piyushdoorwar.ahaarly.ui.auth

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.auth.DeletionNotice
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.day.copyToClipboard
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
fun SignInScreen(
    busy: Boolean,
    error: String?,
    onContinueWithGoogle: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
    updateRequired: (@Composable () -> Unit)? = null,
    deletion: DeletionNotice? = null, rebind: Boolean = false,
    onDeletionAction: () -> Unit = {}, onDismissGate: () -> Unit = {},
    waitlist: com.piyushdoorwar.ahaarly.core.auth.WaitlistReceipt? = null,
    onLeaveWaitlist: () -> Unit = {},
    recoveryOperation: RecoveryOperation? = null,
) {
    if (updateRequired == null && deletion == null && !rebind && waitlist == null) {
        AnimatedSignInContent(busy, error, onContinueWithGoogle, onOpenPrivacy, onOpenTerms)
        return
    }
    val colors = LocalAhaarlyColors.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(AhaarlySpacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        // LK-86: the gate states scroll at large text instead of pushing actions off screen.
        Column(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.l),
        ) {
            AppMark(size = 64.dp, filled = true)
            if (updateRequired != null) {
                updateRequired()
            } else if (deletion != null || rebind) {
                val pending = deletion?.error == "deletion_pending"
                val heading = when {
                    rebind -> "Keep this phone's data?"
                    pending -> "Your account deletion is under review"
                    else -> "We no longer have an Ahaarly account for you"
                }
                val action = when {
                    rebind -> "Keep this phone's data"
                    pending -> "Cancel request"
                    else -> "Start a new account"
                }
                Text(heading, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(if (rebind) "This is the same verified Google account. Reconnect your existing local data to your new Ahaarly account."
                    else "Your data on this phone and in Google Drive remains yours.", color = colors.muted)
                deletion?.reference?.let { DeletionReference(it) }
                deletion?.requestedAt?.let { Text("Requested: ${it.take(10)}") }
                deletion?.deletedAt?.let { Text("Deleted: ${it.take(10)}") }
                error?.let { Text(it, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                PrimaryButton(onClick = { if (!busy) confirm = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(recoveryActionLabel(action, busy, recoveryOperation))
                }
                if (busy) Text("Wait for verification to finish.", color = colors.muted,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(onClick = onDismissGate, enabled = !busy) { Text("Sign out") }
                if (confirm && !busy) AskDialog(onDismissRequest = { confirm = false },
                    title = { Text("$action?") },
                    text = { Text(if (pending) "Withdraw the deletion request and restore account access?"
                        else if (rebind) "Reconnect this phone's data to the new account?"
                        else "Create a fresh Ahaarly account with this Google identity?") },
                    confirmButton = { TextButton(enabled = !busy, onClick = { if (!busy) { confirm = false; onDeletionAction() } }) { Text(action) } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
            } else if (waitlist != null) {
                Text("Ahaarly is full right now", style = MaterialTheme.typography.headlineSmall,
                    color = colors.ink, textAlign = TextAlign.Center)
                Text("Your place in line", color = colors.muted)
                Text(waitlist.position.toString(), style = MaterialTheme.typography.displaySmall, color = colors.ink)
                Text("We check again each time you open the app. You may need to verify your Google account again.",
                    textAlign = TextAlign.Center, color = colors.muted)
                PrimaryButton(onClick = onContinueWithGoogle, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy && recoveryOperation != RecoveryOperation.LEAVE_WAITLIST) "Checking…" else "Check again")
                }
                TextButton(onClick = onLeaveWaitlist, enabled = !busy) {
                    Text(if (busy && recoveryOperation == RecoveryOperation.LEAVE_WAITLIST) "Signing out…" else "Sign out")
                }
                if (busy) Text("Wait for the current account action to finish.", color = colors.muted,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (error != null) Text(error, color = colors.warning, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                TextButton(onClick = onOpenTerms, enabled = !busy) {
                    Text("Terms of Service", color = colors.accent)
                }
                TextButton(onClick = onOpenPrivacy, enabled = !busy) {
                    Text("Privacy Policy", color = colors.accent)
                }
            }
        }
    }
}

/** UC-03: the deletion reference is a code to pass on, so it is selectable and has its own Copy. */
@Composable
private fun DeletionReference(reference: String) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    var status by rememberSaveable(reference) { mutableStateOf<String?>(null) }
    LaunchedEffect(status) {
        if (status == "Copied") {
            kotlinx.coroutines.delay(1600)
            status = null
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        SelectionContainer(Modifier.weight(1f, fill = false)) {
            Text("Reference: $reference", style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = {
            // The receipt is shown only after the clipboard write succeeded; nothing is read back.
            // SEC-15: the deletion reference is not health data.
            status = if (copyToClipboard(context, reference, sensitive = false)) "Copied" else "Couldn't copy. Select the reference to copy it."
        }) { Text("Copy reference") }
    }
    status?.let {
        Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}
