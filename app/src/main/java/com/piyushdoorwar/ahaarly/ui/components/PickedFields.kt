package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.piyushdoorwar.ahaarly.core.format.Spoken
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** LK-99: the text a picked date field shows; an unparseable stored value is shown as it is. */
internal fun pickedDateText(value: String): String =
    runCatching { Spoken.fieldDay(LocalDate.parse(value)) }.getOrDefault(value)

/** LK-99: the text a picked time field shows ("Now" or "Not set" while it may stay empty). */
internal fun pickedTimeText(value: String, is24Hour: Boolean, emptyText: String): String =
    if (value.isBlank()) emptyText
    else runCatching { Spoken.clock(LocalTime.parse(value), is24Hour) }.getOrDefault(value)

/** A read-only field that opens a dialog on tap, Enter or Space, and says so to TalkBack. */
@Composable
private fun PickerField(label: String, text: String, open: () -> Unit, modifier: Modifier, enabled: Boolean, isError: Boolean) {
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction, enabled) {
        interaction.interactions.collect { if (enabled && it is PressInteraction.Release) open() }
    }
    OutlinedTextField(
        value = text, onValueChange = {}, readOnly = true, enabled = enabled, isError = isError, singleLine = true,
        label = { Text(label) }, interactionSource = interaction, colors = ahaarlyOutlinedFieldColors(),
        modifier = modifier
            .onPreviewKeyEvent { event ->
                val activate = event.type == KeyEventType.KeyUp && (event.key == Key.Enter || event.key == Key.Spacebar)
                if (activate && enabled) open()
                activate
            }
            .semantics {
                role = Role.Button
                onClick(label = "Change $label") { if (enabled) open(); enabled }
            },
    )
}

/** LK-99: a date picked with the Material date picker; no day after [max]. [value] is YYYY-MM-DD. */
@Composable
internal fun PickedDateField(
    label: String, value: String, onValue: (String) -> Unit, max: LocalDate,
    modifier: Modifier = Modifier, enabled: Boolean = true, isError: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    PickerField(label, pickedDateText(value), { open = true }, modifier, enabled, isError)
    if (open) {
        val current = runCatching { LocalDate.parse(value) }.getOrNull()?.takeIf { it <= max } ?: max
        DayPickerDialog(current, max, onPick = { onValue(it.toString()); open = false }, onDismiss = { open = false })
    }
}

/** LK-99 / MN-05: the one date picker, opened on [selected]; no day after [max] can be chosen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPickerDialog(selected: LocalDate, max: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = selected.coerceAtMost(max).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcDay(utcTimeMillis) <= max
            override fun isSelectableYear(year: Int): Boolean = year <= max.year
        },
    )
    val picked = state.selectedDateMillis?.let(::utcDay)?.takeIf { it <= max }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        tonalElevation = 0.dp,
        confirmButton = { TextButton(enabled = picked != null, onClick = { picked?.let(onPick) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

private fun utcDay(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate()

/** LK-99: a time picked with the Material time picker in the phone's 12 or 24-hour setting. [value] is HH:mm or blank. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickedTimeField(
    label: String, value: String, onValue: (String) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, isError: Boolean = false, emptyText: String = "Not set",
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val is24Hour = AppClock.is24Hour
    PickerField(label, pickedTimeText(value, is24Hour, emptyText), { open = true }, modifier, enabled, isError)
    if (open) {
        val current = runCatching { LocalTime.parse(value) }.getOrNull() ?: LocalTime.now()
        val state = rememberTimePickerState(initialHour = current.hour, initialMinute = current.minute, is24Hour = is24Hour)
        Dialog(onDismissRequest = { open = false }) {
            Surface(modifier = Modifier.dialogWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(AhaarlySpacing.xl), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.l)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth())
                    TimePicker(state)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { open = false }) { Text("Cancel") }
                        TextButton(onClick = {
                            onValue(LocalTime.of(state.hour, state.minute).toString())
                            open = false
                        }) { Text("OK") }
                    }
                }
            }
        }
    }
}
