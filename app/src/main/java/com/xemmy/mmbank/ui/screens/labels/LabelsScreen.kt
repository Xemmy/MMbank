package com.xemmy.mmbank.ui.screens.labels

import com.xemmy.mmbank.ui.screens.settings.rememberMessageSnackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material.icons.Icons
import com.xemmy.mmbank.ui.designsystem.DialogKind
import com.xemmy.mmbank.ui.designsystem.MMAlertDialog
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMMoreMenu
import com.xemmy.mmbank.ui.designsystem.MMRadioRow
import com.xemmy.mmbank.ui.designsystem.MMTextDialog
import com.xemmy.mmbank.ui.theme.MMSpacing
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.outlined.Label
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.EmptyState
import com.xemmy.mmbank.ui.designsystem.ListRow
import com.xemmy.mmbank.ui.designsystem.LoadingState
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMScaffold
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.rememberNewRowSpotlight
import com.xemmy.mmbank.ui.util.rememberOpenRow
import com.xemmy.mmbank.ui.util.spotlight
import com.xemmy.mmbank.ui.util.stringResource

/** Every label with how many transactions use it: add, rename, merge into another, delete. */
@Composable
fun LabelsScreen(
    onBack: () -> Unit,
    viewModel: LabelsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberOpenRow(rows.orEmpty()) { it.label.id }
    var deleting by remember { mutableStateOf<LabelRow?>(null) }
    var mergeFrom by remember { mutableStateOf<LabelRow?>(null) }

    val listState = rememberLazyListState()
    val newRow = rememberNewRowSpotlight(listState, rows?.map { it.label.id })

    MMScaffold(
        title = SettingsEntry.LABELS.title(rememberSay()),
        onBack = onBack,
        snackbarHost = { SnackbarHost(rememberMessageSnackbar(message, viewModel::consumeMessage)) },
        addLabel = stringResource(R.string.labels_new),
        onAdd = { adding = true },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = MMSpacing.fabClearance),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (rows == null) item(key = "loading") { LoadingState() }
            if (rows?.isEmpty() == true) {
                item(key = "empty") {
                    EmptyState(
                        title = stringResource(R.string.labels_empty_title),
                        icon = Icons.AutoMirrored.Outlined.Label,
                        body = stringResource(R.string.labels_empty_body),
                        actionLabel = stringResource(R.string.labels_new),
                        onAction = { adding = true },
                    )
                }
            }
            items(rows.orEmpty(), key = { it.label.id }) { row ->
                MMCard(Modifier.fillMaxWidth().spotlight(row.label.id in newRow.lit), onClick = { renaming = row }, contentPadding = PaddingValues(vertical = MMSpacing.xs)) {
                    ListRow(
                        title = row.label.name,
                        subtitle = pluralStringResource(R.plurals.transactions_count, row.uses, row.uses),
                        trailing = {
                            MMMoreMenu(
                                of = row.label.name,
                                actions = listOfNotNull(
                                    stringResource(R.string.categories_and_people_rename) to { renaming = row },
                                    (stringResource(R.string.labels_merge_into) to { mergeFrom = row }).takeIf { rows.orEmpty().size > 1 },
                                    stringResource(R.string.bills_delete) to { deleting = row },
                                ),
                            )
                        },
                    )
                }
            }
        }
    }

    if (adding) {
        MMTextDialog(
            title = stringResource(R.string.labels_new),
            confirmLabel = stringResource(R.string.categories_and_people_add),
            onConfirm = { newRow.expect(); viewModel.create(it); adding = false },
            onDismiss = { adding = false },
        )
    }
    renaming?.let { row ->
        MMTextDialog(
            title = stringResource(R.string.labels_rename),
            initial = row.label.name,
            confirmLabel = stringResource(R.string.preferences_save),
            onConfirm = { viewModel.rename(row.label.id, it); renaming = null },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { row ->
        MMDialog(
            title = stringResource(R.string.labels_screen_delete, row.label.name),
            text = pluralStringResource(R.plurals.label_removed_from, row.uses, row.uses),
            confirmLabel = stringResource(R.string.bills_delete),
            onConfirm = { viewModel.delete(row.label.id); deleting = null },
            onDismiss = { deleting = null },
            kind = DialogKind.DESTRUCTIVE,
        )
    }
    mergeFrom?.let { from ->
        // There is no undo, so a tap on a name only picks it.
        var into by remember(from.label.id) { mutableStateOf<Long?>(null) }
        MMAlertDialog(
            onDismissRequest = { mergeFrom = null },
            title = { Text(stringResource(R.string.labels_screen_merge_into, from.label.name)) },
            text = {
                Column {
                    Text(stringResource(R.string.labels_merge_about, from.label.name), style = MaterialTheme.typography.bodyMedium)
                    rows.orEmpty().filter { it.label.id != from.label.id }.forEach { target ->
                        MMRadioRow(target.label.name, selected = into == target.label.id, onClick = { into = target.label.id })
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = into != null,
                    onClick = { into?.let { viewModel.merge(from.label.id, it) }; mergeFrom = null },
                ) { Text(stringResource(R.string.bills_merge)) }
            },
            dismissButton = { TextButton(onClick = { mergeFrom = null }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
}
