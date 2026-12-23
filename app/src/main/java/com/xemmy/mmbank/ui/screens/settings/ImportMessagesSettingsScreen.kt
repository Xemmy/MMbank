package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.ui.designsystem.LocalHideBalances
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMTabs
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.util.messageText
import com.xemmy.mmbank.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.domain.usecase.ImportPastedMessagesUseCase
import com.xemmy.mmbank.domain.usecase.MessageImports
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMProgressBar
import com.xemmy.mmbank.ui.designsystem.progressFraction
import com.xemmy.mmbank.ui.theme.MMSpacing
import com.xemmy.mmbank.ui.theme.MMTheme
import com.xemmy.mmbank.ui.util.pluralStringResource
import com.xemmy.mmbank.ui.util.stringResource

/**
 * Two halves of the same idea — deciding, by example, what the app does with a
 * message.
 *
 * "Import" takes a pasted backlog of bank messages and records them as if they
 * had been captured live (dates read from the messages themselves, anything
 * already in the ledger skipped). "Ignored" takes a pasted example of a
 * message that should never have been captured and mutes everything shaped
 * like it from then on.
 */
@Composable
fun ImportMessagesSettingsScreen(
    onBack: () -> Unit,
    viewModel: ImportMessagesViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    SettingsSubpage(SettingsEntry.IMPORT, onBack = onBack, message = viewModel.statusMessage, onMessageShown = viewModel::clearStatus) {
        MMTabs(
            labels = listOf(stringResource(R.string.backup_diagnostics_import), stringResource(R.string.import_messages_ignored)),
            selected = tab,
            onSelect = { tab = it },
        )
        when (tab) {
            0 -> ImportTab(viewModel)
            else -> IgnoredTab(viewModel)
        }
    }
}

@Composable
private fun ImportTab(viewModel: ImportMessagesViewModel) {
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val running = importing is MessageImports.State.Running
    Text(
        stringResource(R.string.import_paste_about),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = viewModel.importInput,
        onValueChange = { viewModel.importInput = it },
        label = { Text(stringResource(R.string.import_messages_paste_messages)) },
        modifier = Modifier
            .fillMaxWidth()
            // A long paste scrolls inside the box, so the buttons under it stay in reach.
            .heightIn(min = 160.dp, max = 280.dp),
    )
    Button(
        onClick = viewModel::import,
        enabled = !viewModel.busy && !running && viewModel.importInput.isNotBlank(),
    ) {
        val count = viewModel.pendingCount
        Text(if (count > 0) pluralStringResource(R.plurals.import_messages, count.toInt(), count.toInt()) else stringResource(R.string.import_plain))
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) viewModel.importInbox(context) }
    Text(
        stringResource(com.xemmy.mmbank.R.string.import_inbox_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    MMOutlinedButton(
        onClick = {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.READ_SMS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) viewModel.importInbox(context) else permission.launch(android.Manifest.permission.READ_SMS)
        },
        enabled = !viewModel.busy && !running,
    ) { Text(stringResource(com.xemmy.mmbank.R.string.import_inbox_button)) }
    // On a small phone this is below the screen's end, where a tap on Import would seem to do nothing.
    val intoView = remember { BringIntoViewRequester() }
    val focus = LocalFocusManager.current
    var ranThisVisit by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        if (running) {
            ranThisVisit = true
            focus.clearFocus()
        }
        if (ranThisVisit) {
            withFrameNanos { }
            intoView.bringIntoView()
        }
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(intoView)) {
        when (val state = importing) {
            is MessageImports.State.Running -> ImportProgressCard(state)
            is MessageImports.State.Done -> if (state.summary.total > 0) ImportSummaryCard(state.summary)
            is MessageImports.State.Failed -> Text(
                stringResource(R.string.vm_import_failed, state.reason.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MMTheme.colors.danger,
            )
            MessageImports.State.None -> Unit
        }
    }
}

/** How far a running import is; it can take a while, and carries on if the page is left. */
@Composable
private fun ImportProgressCard(state: MessageImports.State.Running) {
    MMCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(MMSpacing.sm)) {
            Text(
                if (state.total == 0) {
                    stringResource(R.string.vm_reading_your_messages)
                } else {
                    stringResource(R.string.import_progress, (state.done + 1).toString(), state.total.toString())
                },
                style = MaterialTheme.typography.titleSmall,
            )
            MMProgressBar(progressFraction(state.done.toDouble(), state.total.toDouble()), tone = null)
            Text(
                stringResource(R.string.import_progress_leave),
                style = MaterialTheme.typography.bodySmall,
                color = MMTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun ImportSummaryCard(summary: ImportPastedMessagesUseCase.Summary) {
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.import_messages_last_import), style = MaterialTheme.typography.titleSmall)
            SummaryLine(stringResource(R.string.import_result_imported), summary.imported)
            SummaryLine(stringResource(R.string.import_result_duplicates), summary.skippedDuplicates)
            SummaryLine(stringResource(R.string.import_result_ignored), summary.ignored)
            SummaryLine(stringResource(R.string.import_result_unread), summary.unparsed)
            if (summary.unparsed > 0) {
                Text(
                    stringResource(R.string.import_unread_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, count: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text("$count", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun IgnoredTab(viewModel: ImportMessagesViewModel) {
    val hidden = LocalHideBalances.current
    val ignored by viewModel.ignored.collectAsStateWithLifecycle()

    Text(
        stringResource(R.string.import_ignore_about),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = viewModel.ignoreInput,
        onValueChange = { viewModel.ignoreInput = it },
        label = { Text(stringResource(R.string.import_messages_paste_an_example_message)) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 110.dp),
    )
    Button(
        onClick = viewModel::addIgnorePattern,
        enabled = !viewModel.busy && viewModel.ignoreInput.isNotBlank(),
    ) { Text(stringResource(R.string.import_messages_ignore_messages_like_this)) }

    KeywordsSection(viewModel)

    if (ignored.isEmpty()) {
        Text(
            stringResource(R.string.import_ignore_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
            Column {
                ignored.forEachIndexed { index, pattern ->
                    if (index > 0) HorizontalDivider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            messageText(pattern.sample, hidden),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { viewModel.deleteIgnorePattern(pattern.id) },
                            enabled = !viewModel.busy,
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_stop_ignoring))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeywordsSection(viewModel: ImportMessagesViewModel) {
    val keywords by viewModel.keywords.collectAsStateWithLifecycle()

    Text(
        stringResource(R.string.import_keyword_about),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = viewModel.keywordInput,
        onValueChange = { viewModel.keywordInput = it },
        label = { Text(stringResource(R.string.import_messages_keyword_or_phrase)) },
        singleLine = true,
        keyboardOptions = MMKeyboard.Exact.last(),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = viewModel::addKeyword,
        enabled = !viewModel.busy && viewModel.keywordInput.isNotBlank(),
    ) { Text(stringResource(R.string.import_messages_ignore_messages_containing_this)) }

    keywords.forEach { item ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(item.keyword, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { viewModel.deleteKeyword(item.id) }, enabled = !viewModel.busy) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_stop_ignoring_keyword))
            }
        }
    }
}
