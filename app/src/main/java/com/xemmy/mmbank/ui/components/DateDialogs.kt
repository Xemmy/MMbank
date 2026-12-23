package com.xemmy.mmbank.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DateRangePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.R
import com.xemmy.mmbank.ui.util.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// The Material pickers work in UTC day-millis, so the conversions stay in UTC.
private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** Picks one day, opened on [date]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDateDialog(date: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = date.toUtcMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let { onPick(it.toUtcDate()) }
                    onDismiss()
                },
            ) { Text(stringResource(R.string.transaction_editor_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    ) {
        // Scrolls where the whole month doesn't fit: a small phone, large text, a phone on its side.
        DatePicker(state = state, modifier = Modifier.verticalScroll(rememberScrollState()))
    }
}

/** Picks a first and a last day, both included; the calendar opens on [start] and [end] when given. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDateRangeDialog(
    start: LocalDate?,
    end: LocalDate?,
    onPick: (start: LocalDate, end: LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = start?.toUtcMillis(),
        initialSelectedEndDateMillis = end?.toUtcMillis(),
    )
    val from = state.selectedStartDateMillis
    val to = state.selectedEndDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = from != null && to != null,
                onClick = { if (from != null && to != null) onPick(from.toUtcDate(), to.toUtcDate()) },
            ) { Text(stringResource(R.string.transactions_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    ) {
        DateRangePicker(
            state = state,
            modifier = Modifier.weight(1f),
            // Material's own title sits against the top edge, where the rounded corners cut it.
            title = {
                DateRangePickerDefaults.DateRangePickerTitle(
                    displayMode = state.displayMode,
                    modifier = Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp),
                )
            },
            headline = {
                DateRangePickerDefaults.DateRangePickerHeadline(
                    selectedStartDateMillis = from,
                    selectedEndDateMillis = to,
                    displayMode = state.displayMode,
                    dateFormatter = remember { DatePickerDefaults.dateFormatter() },
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                )
            },
            showModeToggle = false,
        )
    }
}
