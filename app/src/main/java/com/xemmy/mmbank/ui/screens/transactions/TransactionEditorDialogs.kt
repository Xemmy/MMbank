package com.xemmy.mmbank.ui.screens.transactions

import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.util.Say

import com.xemmy.mmbank.R
import androidx.compose.runtime.saveable.rememberSaveable
import com.xemmy.mmbank.domain.model.Label
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Label
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.domain.model.Account
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.IgnoreKeywordSuggester
import kotlinx.coroutines.launch

@Composable
internal fun NewPersonDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transaction_editor_dialogs_assign_person)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.categories_and_people_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) { Text(stringResource(R.string.categories_and_people_assign)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** The kinds offered when adding/editing by hand, plus [current] when it's one of the rarer ones. */
internal fun editorKindsFor(current: TransactionKind?): List<TransactionKind> {
    val base = listOf(
        TransactionKind.SPEND,
        TransactionKind.INCOME,
        TransactionKind.REFUND,
        TransactionKind.TRANSFER,
        TransactionKind.CARD_PAYMENT,
        TransactionKind.ATM,
    )
    return if (current == null || current in base) base else base + current
}

/** One line under the kind chips saying how the choice counts. */
internal fun kindHint(kind: TransactionKind, transferMode: Boolean, say: Say = Say.English): String = when (kind) {
    TransactionKind.SPEND -> say("activity_kind_hint_spend", "Counts as spending")
    TransactionKind.ATM -> say("activity_kind_hint_atm", "Cash taken out — counts as spending")
    TransactionKind.INCOME -> say("activity_kind_hint_income", "Counts as money received")
    TransactionKind.REFUND -> say("activity_kind_hint_refund", "Money back — lowers spending, not income")
    TransactionKind.TRANSFER ->
        if (transferMode) say("activity_kind_hint_transfer_pair", "Between your accounts — saved as two linked sides, not spending")
        else say("activity_kind_hint_transfer", "Between your accounts — not spending or income")
    TransactionKind.CARD_PAYMENT ->
        if (transferMode) say("activity_kind_hint_card_payment_pair", "Paying a card off — saved as two linked sides; purchases already counted")
        else say("activity_kind_hint_card_payment", "Paying a card off — purchases on the card already counted")
    TransactionKind.CASHBACK -> say("activity_kind_hint_cashback", "Rewards — shown on Cashback, not in totals")
    TransactionKind.ADJUSTMENT -> say("activity_kind_hint_adjustment", "Balance correction — not in totals")
}

@Composable
internal fun TransferAccountPicker(
    label: String,
    accounts: List<Account>,
    selectedId: Long?,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onSelect: (Account?) -> Unit,
) {
    val selected = accounts.firstOrNull { it.id == selectedId }
    Box {
        MMOutlinedButton(onClick = { onOpenChange(true) }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: " + (selected?.let { "${it.name} · ${it.currencyCode}" } ?: stringResource(R.string.transaction_editor_dialogs_outside_not_tracked)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.transaction_editor_dialogs_outside_not_tracked)) },
                onClick = { onOpenChange(false); onSelect(null) },
            )
            accounts.forEach { account ->
                DropdownMenuItem(
                    text = { Text("${account.name} · ${account.currencyCode}") },
                    onClick = { onOpenChange(false); onSelect(account) },
                )
            }
        }
    }
}

@Composable
internal fun RenameSenderDialog(
    sender: String,
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onReset: () -> Unit,
) {
    var label by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transaction_editor_dialogs_rename_bank)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.activity_show_a_friendly_name_for_everywhere_it_a, sender),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.transaction_editor_dialogs_display_name)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = label.isNotBlank(), onClick = { onSave(label.trim()) }) { Text(stringResource(R.string.preferences_save)) }
        },
        dismissButton = { TextButton(onClick = onReset) { Text(stringResource(R.string.transaction_editor_dialogs_reset_to_default)) } },
    )
}

/**
 * Delete confirmation that doubles as "this message was wrong": besides a
 * plain delete it can also mute future look-alikes ([onDeleteIgnoreSimilar])
 * or any message containing a phrase ([onDeleteIgnoreKeyword]). The ignore
 * options only show for captured messages, i.e. when [rawMessage] is present;
 * pass null for [onDeleteIgnoreKeyword] (bulk) to hide the keyword option.
 */
@Composable
internal fun DeleteWithIgnoreDialog(
    title: String,
    rawMessage: String?,
    merchant: String?,
    onDelete: () -> Unit,
    onDeleteIgnoreSimilar: () -> Unit,
    onDeleteIgnoreKeyword: ((String) -> Unit)?,
    onDismiss: () -> Unit,
) {
    var keywordMode by remember { mutableStateOf(false) }
    var keyword by remember(rawMessage, merchant) {
        mutableStateOf(IgnoreKeywordSuggester.suggest(rawMessage, merchant))
    }
    val canIgnore = !rawMessage.isNullOrBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.transaction_editor_dialogs_this_can_t_be_undone))
                if (canIgnore) {
                    Text(
                        stringResource(R.string.activity_captured_wrongly_you_can_also_stop_simil),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (keywordMode && onDeleteIgnoreKeyword != null) {
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = { Text(stringResource(R.string.transaction_editor_dialogs_ignore_messages_containing)) },
                        supportingText = { Text(stringResource(R.string.transaction_editor_dialogs_must_appear_in_this_message)) },
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (canIgnore) {
                    if (keywordMode && onDeleteIgnoreKeyword != null) {
                        TextButton(
                            enabled = IgnoreKeywordSuggester.isValid(keyword, rawMessage),
                            onClick = { onDeleteIgnoreKeyword(keyword.trim()) },
                        ) { Text(stringResource(R.string.activity_delete_ignore, keyword.trim())) }
                    } else {
                        TextButton(onClick = onDeleteIgnoreSimilar) { Text(stringResource(R.string.transaction_editor_dialogs_delete_ignore_similar)) }
                        if (onDeleteIgnoreKeyword != null) {
                            TextButton(onClick = { keywordMode = true }) { Text(stringResource(R.string.transaction_editor_dialogs_delete_ignore_containing)) }
                        }
                    }
                }
                TextButton(onClick = onDelete) { Text(stringResource(R.string.transaction_editor_dialogs_delete_only)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** Edits one payment's note from its detail sheet; saving it empty removes the note. */
@Composable
internal fun NoteDialog(current: String, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var note by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transaction_detail_note)) },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(R.string.transaction_editor_note_optional)) },
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(note.trim().takeIf { it.isNotEmpty() }) }) { Text(stringResource(R.string.preferences_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}

/** Picks the labels of one payment from its detail sheet. */
@Composable
internal fun LabelsDialog(
    allLabels: List<Label>,
    current: Set<Long>,
    onDismiss: () -> Unit,
    /** Creates (or finds) a label by name; the result is ticked at once. */
    onCreate: suspend (String) -> Label?,
    onSave: (Set<Long>) -> Unit,
) {
    var selected by remember { mutableStateOf(current) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transaction_editor_labels)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LabelPicker(
                    allLabels = allLabels,
                    selected = selected,
                    onToggle = { id -> selected = if (id in selected) selected - id else selected + id },
                    onCreate = { name -> scope.launch { onCreate(name)?.let { selected = selected + it.id } } },
                    showTitle = false,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected) }) { Text(stringResource(R.string.preferences_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}
