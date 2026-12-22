package com.piyushdoorwar.ahaarly.ui.settings

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.goal.BodyField
import com.piyushdoorwar.ahaarly.core.goal.BodyKind
import com.piyushdoorwar.ahaarly.core.goal.Reading
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.goal.BodyReadings
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.ZoneId

/** One field's part of the Profile draft. */
internal class BodyInput(val draft: String?, val saved: Reading?, val issue: String?, val onDraft: (String?) -> Unit)

/** CG-26: a permission result this fast means Android showed no request. */
private const val NO_DIALOG_MS = 600L

/** CG-23..CG-27: Weight and Height, their source lines, and the reasons there is no reading to show. */
@Composable
internal fun BodyMeasureFields(
    vm: SettingsViewModel, readings: BodyReadings?, enabled: Boolean, automatic: Boolean,
    weight: BodyInput, height: BodyInput,
) {
    val colors = LocalAhaarlyColors.current
    val context = LocalContext.current
    val granted by vm.permissions.collectAsStateWithLifecycle()
    var askedAt by remember { mutableLongStateOf(0L) }
    val wanted = vm.bodyPermissions()
    val launcher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { result ->
        if (result.none { it in wanted } && SystemClock.elapsedRealtime() - askedAt < NO_DIALOG_MS) {
            runCatching { context.startActivity(vm.gateway.manageDataIntent()) }
        }
        vm.goalPermissionsChanged()
        vm.loadBodyReadings()
    }
    // CG-27: read each time the page opens or the app comes back to it.
    LifecycleResumeEffect(Unit) {
        vm.refreshPermissions()
        vm.loadBodyReadings()
        onPauseOrDispose { }
    }
    DisposableEffect(Unit) { onDispose { vm.clearBodyReadings() } }
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        ProfilePair(
            first = { BodyMeasureField(BodyKind.WEIGHT, weight, readings?.weights.orEmpty(), enabled) },
            second = { BodyMeasureField(BodyKind.HEIGHT, height, readings?.heights.orEmpty(), enabled) },
        )
        Text("Used for automatic targets. A value you type stays on this phone.",
            color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        if (readings?.failed == true) {
            Text("Couldn't read Health Connect.", color = colors.warning, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            TextButton(onClick = vm::loadBodyReadings, enabled = enabled) { Text("Try again") }
        }
        val missing = wanted - granted
        if (automatic && readings?.available == true && missing.isNotEmpty()) {
            TextButton(onClick = { askedAt = SystemClock.elapsedRealtime(); launcher.launch(missing) }, enabled = enabled) {
                Text("Read from Health Connect")
            }
        }
    }
}

@Composable
private fun BodyMeasureField(kind: BodyKind, input: BodyInput, readings: List<Reading>, enabled: Boolean) {
    val colors = LocalAhaarlyColors.current
    val zone = ZoneId.systemDefault()
    val view = BodyField.view(kind, input.draft, input.saved, readings, DayBoundary.dayOf(Instant.now(), zone), zone)
    var value by remember { mutableStateOf(TextFieldValue(view.text)) }
    if (value.text != view.text) value = TextFieldValue(view.text, TextRange(view.text.length))
    var focused by remember { mutableStateOf(false) }
    // CG-25: typing replaces a shown reading. A frame later, so the tap's cursor does not undo it.
    LaunchedEffect(focused, view.showsReading) {
        if (focused && view.showsReading) {
            withFrameNanos { }
            value = value.copy(selection = TextRange(0, value.text.length))
        }
    }
    val lines = listOfNotNull(input.issue) + view.lines
    OutlinedTextField(
        value,
        { next ->
            val changed = next.text != value.text
            value = next
            if (changed) input.onDraft(next.text)
        },
        Modifier.fillMaxWidth()
            .onFocusChanged {
                if (focused && !it.isFocused && view.restoresOnBlur) input.onDraft(null)
                focused = it.isFocused
            }
            .semantics { contentDescription = view.spoken },
        label = { Text("${kind.label} (${kind.unit})") }, placeholder = { Text("Optional") }, singleLine = true,
        suffix = { Text(kind.unit) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = input.issue != null,
        enabled = enabled, colors = ahaarlyOutlinedFieldColors(),
        supportingText = if (lines.isEmpty()) null else ({
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                lines.forEach { Text(it, color = if (it == input.issue) colors.danger else colors.muted) }
            }
        }),
    )
}
