package com.xemmy.mmbank.ui.screens.labels

import com.xemmy.mmbank.ui.theme.MMSpacing
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import com.xemmy.mmbank.ui.screens.settings.title
import com.xemmy.mmbank.ui.screens.settings.SettingsEntry
import com.xemmy.mmbank.ui.util.rememberSay
import androidx.compose.foundation.layout.padding
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.stringResource

/** Every label with how many transactions use it: add, rename, merge into another, delete. */
@Composable
fun LabelsScreen(
    onBack: () -> Unit,
    viewModel: LabelsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LabelRow?>(null) }
    var deleting by remember { mutableStateOf<LabelRow?>(null) }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var mergeFrom by remember { mutableStateOf<LabelRow?>(null) }

    MMScaffold(
        title = SettingsEntry.LABELS.title(rememberSay()),
        onBack = onBack,
        actions = { TextButton(onClick = { adding = true }) { Text(stringResource(R.string.categories_and_people_add)) } },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            message?.let { msg ->
                item { Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            if (rows.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.labels_none_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MMTheme.colors.textSecondary,
                    )
                }
            }
            items(rows, key = { it.label.id }) { row ->
                MMCard(Modifier.fillMaxWidth(), onClick = { menuFor = row.label.id }, contentPadding = PaddingValues(vertical = MMSpacing.xs)) {
                    ListRow(
                        title = row.label.name,
                        subtitle = pluralStringResource(R.plurals.transactions_count, row.uses, row.uses),
                        trailing = {
                            androidx.compose.foundation.layout.Box {
                                TextButton(onClick = { menuFor = row.label.id }) { Text(stringResource(R.string.subscription_manual_ui_edit)) }
                                DropdownMenu(expanded = menuFor == row.label.id, onDismissRequest = { menuFor = null }) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.categories_and_people_rename)) }, onClick = { menuFor = null; renaming = row })
                                    if (rows.size > 1) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.labels_merge_into)) }, onClick = { menuFor = null; mergeFrom = row })
                                    }
                                    DropdownMenuItem(text = { Text(stringResource(R.string.bills_delete)) }, onClick = { menuFor = null; deleting = row })
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (adding) NameDialog(stringResource(R.string.labels_new), "", { adding = false }) { viewModel.create(it); adding = false }
    renaming?.let { row -> NameDialog(stringResource(R.string.labels_rename), row.label.name, { renaming = null }) { viewModel.rename(row.label.id, it); renaming = null } }
    deleting?.let { row ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.labels_screen_delete, row.label.name)) },
            text = { Text(pluralStringResource(R.plurals.label_removed_from, row.uses, row.uses)) },
            confirmButton = { TextButton(onClick = { viewModel.delete(row.label.id); deleting = null }) { Text(stringResource(R.string.bills_delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
    mergeFrom?.let { from ->
        AlertDialog(
            onDismissRequest = { mergeFrom = null },
            title = { Text(stringResource(R.string.labels_screen_merge_into, from.label.name)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    rows.filter { it.label.id != from.label.id }.forEach { target ->
                        TextButton(onClick = { viewModel.merge(from.label.id, target.label.id); mergeFrom = null }) { Text(target.label.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { mergeFrom = null }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.categories_and_people_name)) }, singleLine = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name) }) { Text(stringResource(R.string.preferences_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
    )
}
