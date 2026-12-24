package com.xemmy.mmbank.ui.screens.paylater

import androidx.compose.material3.TextButton
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.PayLaterCadence
import com.xemmy.mmbank.ui.components.PickDateDialog
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.rememberDateText
import com.xemmy.mmbank.ui.util.stringResource
import java.time.LocalDate

/**
 * A labelled button showing [date]; tapping opens a date picker. With [onClear] the date is optional:
 * the button says "None" until one is picked (the calendar opens on [opensAt]), and it can be removed.
 */
@Composable
internal fun DatePickField(
    label: String,
    date: LocalDate?,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    opensAt: LocalDate = LocalDate.now(),
    onClear: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        FieldLabel(label)
        MMOutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            PickedText(label, date?.let { rememberDateText().weekdayDate(it) } ?: stringResource(R.string.pay_later_fields_none))
        }
        if (date != null && onClear != null) {
            TextButton(onClick = onClear) { Text(stringResource(R.string.goals_remove_date)) }
        }
    }
    if (open) PickDateDialog(date ?: opensAt, onPick = onPick, onDismiss = { open = false })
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
        FieldLabel(label)
        MMOutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { PickedText(label, current) }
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

/** The name above a button that holds a choice; TalkBack hears it on the button. */
@Composable
private fun FieldLabel(label: String) {
    Text(
        label,
        modifier = Modifier.clearAndSetSemantics {},
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What was picked. TalkBack reads "First payment: Mon, 4 Jan", because the date alone doesn't say which one it is. */
@Composable
private fun PickedText(label: String, value: String) {
    val spoken = stringResource(R.string.cd_action_about, label, value)
    Text(value, modifier = Modifier.semantics { contentDescription = spoken })
}

internal fun PayLaterCadence.labelRes(): Int = when (this) {
    PayLaterCadence.WEEKLY -> R.string.recurrence_weekly
    PayLaterCadence.BIWEEKLY -> R.string.recurrence_biweekly
    PayLaterCadence.MONTHLY -> R.string.recurrence_monthly
}
