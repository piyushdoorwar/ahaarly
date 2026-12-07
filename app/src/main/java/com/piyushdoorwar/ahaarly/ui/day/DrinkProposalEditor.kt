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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Composable
internal fun DrinkProposalEditor(row: DrinkEntry, onDismiss: () -> Unit, onSave: (DrinkEntry) -> Unit, onRemove: () -> Unit) {
    val clock = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val stored = remember(row) { Instant.ofEpochMilli(row.consumedAt).atOffset(ZoneOffset.ofTotalSeconds(row.offsetSeconds)) }
    val originalTime = stored.format(clock)
    var amount by remember(row) { mutableStateOf(row.volumeMl.toBigDecimal().stripTrailingZeros().toPlainString()) }
    var date by remember(row) { mutableStateOf(row.date) }
    var time by remember(row) { mutableStateOf(originalTime) }
    val now = Instant.now()
    val parsed = amount.trim().toDoubleOrNull()
    val dateTime = if (time == originalTime && date == row.date) stored else runCatching {
        EntryTime.resolve(LocalDate.parse(date), LocalTime.parse(time), MealType.UNKNOWN, now,
            ZoneId.systemDefault()).toOffsetDateTime()
    }.getOrNull()
    val validTime = dateTime != null && !dateTime.toInstant().isAfter(now)
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Edit ${row.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount drunk in mL") }, singleLine = true,
                    isError = !validDrinkMl(parsed), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (row.foodEntryId == null) {
                    OutlinedTextField(date, { date = it }, label = { Text("Food day (YYYY-MM-DD)") }, singleLine = true)
                    OutlinedTextField(time, { time = it }, label = { Text("Time (HH:mm)") }, singleLine = true, isError = !validTime)
                } else Text("The drink uses the linked food entry's date and time.")
                TextButton(onClick = onRemove) { Text("Remove drink") }
            }
        },
        confirmButton = { TextButton(enabled = validDrinkMl(parsed) && validTime, onClick = {
            val at = requireNotNull(dateTime)
            onSave(row.copy(volumeMl = requireNotNull(parsed), date = date, consumedAt = at.toInstant().toEpochMilli(),
                offsetSeconds = at.offset.totalSeconds))
        }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
