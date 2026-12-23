package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.ui.foods.number
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal enum class DrinkProposalIssue(val message: String) {
    AMOUNT("Enter an amount greater than 0 and at most 100,000 mL."),
    DATE("Enter a valid food day (YYYY-MM-DD)."),
    TIME("Enter a valid time (HH:mm)."),
    FUTURE("Choose a time that is not in the future."),
}

internal data class DrinkProposalValidation(val entry: DrinkEntry? = null, val issue: DrinkProposalIssue? = null)

/** CF-04a / LK-27: the explanation and Apply share the same validated candidate. */
internal fun validateDrinkProposalEdit(
    row: DrinkEntry, amount: String, date: String, time: String, now: Instant, zone: ZoneId,
): DrinkProposalValidation {
    fun blocked(issue: DrinkProposalIssue) = DrinkProposalValidation(issue = issue)
    val parsed = amount.number()?.takeIf(::validDrinkMl) ?: return blocked(DrinkProposalIssue.AMOUNT)
    val stored = Instant.ofEpochMilli(row.consumedAt).atOffset(ZoneOffset.ofTotalSeconds(row.offsetSeconds))
    val linked = row.foodEntryId != null
    val foodDate = if (linked) row.date else date
    val day = runCatching { LocalDate.parse(foodDate) }.getOrNull() ?: return blocked(DrinkProposalIssue.DATE)
    val at = if (linked || (date == row.date && time == stored.format(DateTimeFormatter.ofPattern("HH:mm")))) stored else {
        val clock = runCatching { LocalTime.parse(time) }.getOrNull() ?: return blocked(DrinkProposalIssue.TIME)
        EntryTime.resolve(day, clock, MealType.UNKNOWN, now, zone).toOffsetDateTime()
    }
    if (at.toInstant().isAfter(now)) return blocked(DrinkProposalIssue.FUTURE)
    return DrinkProposalValidation(row.copy(volumeMl = parsed, date = foodDate,
        consumedAt = at.toInstant().toEpochMilli(), offsetSeconds = at.offset.totalSeconds))
}

@Composable
internal fun DrinkProposalEditor(row: DrinkEntry, onDismiss: () -> Unit, onSave: (DrinkEntry) -> Unit, onRemove: () -> Unit,
    busy: Boolean = false, canSubmit: Boolean = true, progress: String? = null, saveError: String? = null,
    emptyVolume: Boolean = false) {
    val clock = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val stored = remember(row) { Instant.ofEpochMilli(row.consumedAt).atOffset(ZoneOffset.ofTotalSeconds(row.offsetSeconds)) }
    val originalTime = stored.format(clock)
    var amount by remember(row) { mutableStateOf(if (emptyVolume) "" else row.volumeMl.toBigDecimal().stripTrailingZeros().toPlainString()) }
    var date by remember(row) { mutableStateOf(row.date) }
    var time by remember(row) { mutableStateOf(originalTime) }
    val validation = validateDrinkProposalEdit(row, amount, date, time, Instant.now(), ZoneId.systemDefault())
    val reason = when {
        busy -> progress ?: "Working…"
        !canSubmit -> saveError ?: "Another action is in progress. Try again when it finishes."
        else -> validation.issue?.message
    }
    val removeReason = if (busy || !canSubmit) reason else null
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, title = { Text("Edit ${row.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                OutlinedTextField(amount, { amount = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Amount drunk in mL") }, enabled = !busy, singleLine = true,
                    isError = validation.issue == DrinkProposalIssue.AMOUNT, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (row.foodEntryId == null) {
                    // LK-99: picked, not typed.
                    com.piyushdoorwar.ahaarly.ui.components.PickedDateField("Food day", date, { date = it },
                        max = com.piyushdoorwar.ahaarly.core.time.DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault()),
                        enabled = !busy, isError = validation.issue == DrinkProposalIssue.DATE)
                    com.piyushdoorwar.ahaarly.ui.components.PickedTimeField("Time", time, { time = it }, enabled = !busy,
                        isError = validation.issue == DrinkProposalIssue.TIME || validation.issue == DrinkProposalIssue.FUTURE)
                } else Text("The drink uses the linked food entry's date and time.")
                if (!emptyVolume) TextButton(enabled = !busy && canSubmit,
                    modifier = Modifier.semantics { if (removeReason != null) stateDescription = removeReason },
                    onClick = onRemove) { Text(if (busy && progress?.startsWith("Removing") == true) progress else "Remove drink") }
                if (!busy && saveError != null) Text(saveError, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                if (reason != null && reason != saveError) Text(reason, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = reason == null && validation.entry != null,
            modifier = Modifier.semantics { if (reason != null) stateDescription = reason },
            onClick = { if (reason == null) validation.entry?.let(onSave) }
        ) { Text(if (busy) progress ?: "Working…" else "Apply") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } },
    )
}
