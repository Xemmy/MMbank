package com.xemmy.mmbank.ui.screens.paylater

import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.PayLaterCadence
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** A labelled button showing [date]; tapping opens a date picker. */
@Composable
internal fun DatePickField(label: String, date: LocalDate, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MMOutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(rememberDateText().weekdayDate(date))
        }
    }
    if (open) PickDateDialog(date, onPick = onPick, onDismiss = { open = false })
}

/** The date picker itself, opened on [date]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDateDialog(date: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text(stringResource(R.string.transaction_editor_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    ) { DatePicker(state = state) }
}

/** A labelled dropdown over [accounts]; [allowNone] adds a leading "None" entry that picks null. */
@Composable
internal fun AccountPickField(
    label: String,
    accounts: List<Account>,
    selectedId: Long?,
    allowNone: Boolean,
    onPick: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val current = accounts.firstOrNull { it.id == selectedId }?.name
        ?: stringResource(if (allowNone) R.string.pay_later_fields_none else R.string.pay_later_choose_account)
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MMOutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(current) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowNone) {
                DropdownMenuItem(text = { Text(stringResource(R.string.pay_later_fields_none)) }, onClick = { onPick(null); open = false })
            }
            accounts.forEach { a ->
                DropdownMenuItem(text = { Text(a.name) }, onClick = { onPick(a.id); open = false })
            }
        }
    }
}

internal fun PayLaterCadence.labelRes(): Int = when (this) {
    PayLaterCadence.WEEKLY -> R.string.recurrence_weekly
    PayLaterCadence.BIWEEKLY -> R.string.recurrence_biweekly
    PayLaterCadence.MONTHLY -> R.string.recurrence_monthly
}
