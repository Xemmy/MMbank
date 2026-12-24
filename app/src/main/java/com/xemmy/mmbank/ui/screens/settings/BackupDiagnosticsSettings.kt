package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.PaddingValues
import com.xemmy.mmbank.R
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.xemmy.mmbank.data.backup.BackupPasswordRules
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.diagnostics.Diagnostics
import com.xemmy.mmbank.domain.parser.CaptureSenderStats
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.Banner
import com.xemmy.mmbank.ui.designsystem.DialogKind
import com.xemmy.mmbank.ui.designsystem.MMButtonRow
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMDialog
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMKeyboard
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.ui.designsystem.MMTone
import com.xemmy.mmbank.ui.designsystem.last
import com.xemmy.mmbank.ui.util.rememberSay
import com.xemmy.mmbank.ui.util.stringResource
import com.xemmy.mmbank.util.CaptureAccess
import com.xemmy.mmbank.ui.theme.LedgerColors
import com.xemmy.mmbank.util.replaceDocument
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Subpage: Backup & restore
// ---------------------------------------------------------------------------

@Composable
fun BackupSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    SettingsSubpage(SettingsEntry.BACKUP, onBack = onBack, message = viewModel.statusMessage, onMessageShown = viewModel::clearStatus) {
        // A backup file holds the real data, and restoring one would end Demo mode without asking who it is.
        HiddenInDemo {
            BackupSection(viewModel)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            RetentionSection(viewModel)
        }
    }
}

// ---------------------------------------------------------------------------
// Subpage: Diagnostics
// ---------------------------------------------------------------------------

@Composable
fun DiagnosticsSettingsScreen(onBack: () -> Unit) {
    SettingsSubpage(SettingsEntry.DIAGNOSTICS, onBack = onBack) {
        HiddenInDemo { DiagnosticsSection() }
    }
}

// ---------------------------------------------------------------------------
// Shared pieces reused by the subpages
// ---------------------------------------------------------------------------

@Composable
private fun BackupSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val cantRead = stringResource(R.string.backup_cant_read_file)

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup { bytes ->
                context.contentResolver.replaceDocument(uri, bytes)
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackup {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error(cantRead)
            }
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCsv { text ->
                context.contentResolver.replaceDocument(uri, text.toByteArray(Charsets.UTF_8))
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.chooseAutoBackupFolder(uri.toString())
        }
    }
    val auto by viewModel.autoBackup.collectAsStateWithLifecycle()
    // First on the page: Home's "Fix" and the red line in the Settings menu lead here.
    auto.failureText(rememberSay())?.takeIf { !auto.running }?.let { why ->
        Banner(
            tone = MMTone.WARNING,
            title = stringResource(R.string.home_backup_not_working),
            body = why,
            modifier = Modifier.fillMaxWidth(),
            actions = {
                TextButton(onClick = { folderLauncher.launch(null) }, enabled = !viewModel.busy) {
                    Text(stringResource(R.string.auto_backup_change_folder))
                }
                TextButton(onClick = viewModel::backUpNow, enabled = !viewModel.busy) {
                    Text(stringResource(R.string.auto_backup_now))
                }
            },
        )
    }

    Text(
        stringResource(R.string.backup_about),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = viewModel.backupPassword,
        onValueChange = { viewModel.backupPassword = it },
        label = { Text(stringResource(R.string.backup_diagnostics_backup_password)) },
        singleLine = true,
        keyboardOptions = MMKeyboard.Secret,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = viewModel.backupPasswordConfirm,
        onValueChange = { viewModel.backupPasswordConfirm = it },
        label = { Text(stringResource(R.string.backup_diagnostics_confirm_password_for_export)) },
        singleLine = true,
        keyboardOptions = MMKeyboard.Secret.last(),
        isError = BackupPasswordRules.mismatch(viewModel.backupPassword, viewModel.backupPasswordConfirm),
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
    var confirmImport by remember { mutableStateOf(false) }
    if (confirmImport) {
        MMDialog(
            title = stringResource(R.string.backup_diagnostics_replace_all_data),
            text = stringResource(R.string.backup_replace_about),
            confirmLabel = stringResource(R.string.backup_diagnostics_choose_backup),
            onConfirm = {
                confirmImport = false
                importLauncher.launch(arrayOf("*/*"))
            },
            onDismiss = { confirmImport = false },
            kind = DialogKind.DESTRUCTIVE,
        )
    }
    MMButtonRow {
        Button(
            onClick = {
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                    .format(java.util.Date())
                exportLauncher.launch("mmbank-backup-$stamp.mmb")
            },
            enabled = BackupPasswordRules.canExport(viewModel.backupPassword, viewModel.backupPasswordConfirm) &&
                !viewModel.busy,
        ) { Text(stringResource(R.string.backup_diagnostics_export)) }
        MMOutlinedButton(
            onClick = { confirmImport = true },
            enabled = BackupPasswordRules.canImport(viewModel.backupPassword) && !viewModel.busy,
        ) { Text(stringResource(R.string.backup_diagnostics_import)) }
    }
    if (viewModel.backupPassword.isNotEmpty() && viewModel.backupPassword.length < 6) {
        Text(
            stringResource(R.string.backup_password_short),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text(stringResource(R.string.auto_backup_title), style = MaterialTheme.typography.titleSmall)
    Text(
        stringResource(R.string.auto_backup_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val canTurnOn = viewModel.canTurnOnAutoBackup
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
        SettingsSwitchRow(
            title = stringResource(R.string.auto_backup_every_week),
            description = if (auto.enabled || canTurnOn) null else stringResource(R.string.auto_backup_needs),
            checked = auto.enabled,
            onCheckedChange = { viewModel.setAutoBackup(it) },
            enabled = !viewModel.busy && (auto.enabled || canTurnOn),
        )
    }
    auto.line(rememberSay())?.let { line ->
        Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    MMButtonRow {
        if (auto.enabled) {
            MMOutlinedButton(onClick = viewModel::backUpNow, enabled = !viewModel.busy && !auto.running) {
                Text(stringResource(R.string.auto_backup_now))
            }
        }
        MMOutlinedButton(onClick = { folderLauncher.launch(null) }, enabled = !viewModel.busy) {
            Text(
                stringResource(
                    if (viewModel.autoBackupFolder.isBlank()) R.string.auto_backup_choose_folder else R.string.auto_backup_change_folder,
                ),
            )
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text(
        stringResource(R.string.backup_csv_about),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    MMOutlinedButton(
        onClick = {
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                .format(java.util.Date())
            csvLauncher.launch("mmbank-$stamp.csv")
        },
        enabled = !viewModel.busy,
    ) { Text(stringResource(R.string.backup_diagnostics_export_csv)) }
}

/**
 * Opt-in weekly prune of old, unremarkable transaction history (see
 * [com.xemmy.mmbank.data.retention.TransactionRetentionWorker]). Placed next
 * to backups since both are about how much history the ledger carries.
 * Off by default -- picking "Forever" cancels the schedule entirely.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetentionSection(viewModel: SettingsViewModel) {
    Text(stringResource(R.string.backup_diagnostics_transaction_history), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text(
        stringResource(R.string.backup_retention_about),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val say = rememberSay()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TRANSACTION_RETENTION_OPTIONS_MONTHS.forEach { months ->
            MMFilterChip(
                label = transactionRetentionLabel(months, say),
                selected = viewModel.transactionRetentionMonths == months,
                onClick = { viewModel.updateTransactionRetentionMonths(months) },
            )
        }
    }
    LaunchedEffect(Unit) { viewModel.refreshRetentionPreview() }
    viewModel.retentionPreview?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/**
 * Shows what [com.xemmy.mmbank.diagnostics.Diagnostics] has recorded: the last
 * fatal (uncaught) crash, and any non-fatal errors that a screen caught and
 * recovered from instead of crashing. Lets a crash be reported by screenshot
 * or copy-paste instead of requiring adb/logcat.
 */
@Composable
private fun DiagnosticsSection() {
    val context = LocalContext.current
    var crashText by remember { mutableStateOf<String?>(null) }
    var errorsText by remember { mutableStateOf<String?>(null) }
    var captureText by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    LifecycleResumeEffect(refreshKey) {
        crashText = Diagnostics.readCrash(context)
        errorsText = Diagnostics.readErrors(context)
        captureText = Diagnostics.readCaptureLog(context)
        onPauseOrDispose { }
    }

    if (crashText == null && errorsText == null && captureText == null) {
        Text(
            stringResource(R.string.diagnostics_nothing),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    crashText?.let {
        DiagnosticsLogCard(
            title = stringResource(R.string.diagnostics_last_crash),
            text = it,
            onClear = {
                Diagnostics.clearCrash(context)
                refreshKey++
            },
        )
    }
    captureText?.let { log ->
        val senders = remember(log) { CaptureSenderStats.fromLog(log) }
        if (senders.isNotEmpty()) {
            MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.backup_diagnostics_capture_by_sender), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.diagnostics_senders_about),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    senders.take(8).forEach { stat ->
                        Text(
                            CaptureSenderStats.describe(stat, rememberSay()),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (stat.unmatched > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
    captureText?.let {
        DiagnosticsLogCard(
            title = stringResource(R.string.diagnostics_capture_log),
            text = it,
            onClear = {
                Diagnostics.clearCaptureLog(context)
                refreshKey++
            },
        )
    }
    errorsText?.let {
        DiagnosticsLogCard(
            title = stringResource(R.string.diagnostics_errors),
            text = it,
            onClear = {
                Diagnostics.clearErrors(context)
                refreshKey++
            },
        )
    }
}

@Composable
internal fun DiagnosticsLogCard(title: String, text: String, onClear: () -> Unit) {
    val chooserTitle = stringResource(R.string.diagnostics_share_log)
    val context = LocalContext.current
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    text,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        // Technical text: it reads left to right in Arabic too.
                        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                    ),
                )
            }
            MMButtonRow {
                MMOutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(send, chooserTitle))
                }) { Text(stringResource(R.string.backup_diagnostics_share)) }
                MMOutlinedButton(onClick = onClear) { Text(stringResource(R.string.backup_diagnostics_clear)) }
            }
        }
    }
}

@Composable
internal fun PermissionCard(
    title: String,
    granted: Boolean,
    description: String,
    buttonLabel: String,
    /** The page behind the button is worth opening when everything is allowed too. */
    offerWhenGranted: Boolean = false,
    onClick: () -> Unit,
) {
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = if (granted) LedgerColors.credit else MaterialTheme.colorScheme.error,
                )
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!granted || offerWhenGranted) {
                MMOutlinedButton(onClick = onClick) { Text(buttonLabel) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Permission checks (also drive the root menu's status subtitles)
// ---------------------------------------------------------------------------

internal fun isNotificationAccessGranted(context: Context): Boolean = CaptureAccess.notificationAccess(context)

internal fun isSmsGranted(context: Context): Boolean = CaptureAccess.sms(context)

internal fun isBatteryExempt(context: Context): Boolean = CaptureAccess.batteryExempt(context)
