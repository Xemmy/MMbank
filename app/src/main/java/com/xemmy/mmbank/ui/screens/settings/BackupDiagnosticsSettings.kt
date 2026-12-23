package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.res.stringResource
import com.xemmy.mmbank.R
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.xemmy.mmbank.data.backup.BackupPasswordRules
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.data.ai.AiCallLogStore
import com.xemmy.mmbank.diagnostics.Diagnostics
import com.xemmy.mmbank.domain.ai.AiEndpointNormalizer
import com.xemmy.mmbank.domain.ai.AiProviderMode
import com.xemmy.mmbank.domain.ai.AiResponseParser
import com.xemmy.mmbank.domain.ai.AiTransactionPrompt
import com.xemmy.mmbank.domain.ai.LoopbackGuard
import com.xemmy.mmbank.domain.model.BackgroundStyle
import com.xemmy.mmbank.domain.parser.CaptureSenderStats
import com.xemmy.mmbank.domain.people.PersonCounts
import com.xemmy.mmbank.ui.AppViewModelProvider
import com.xemmy.mmbank.ui.designsystem.MMCard
import com.xemmy.mmbank.ui.designsystem.MMFilterChip
import com.xemmy.mmbank.ui.designsystem.MMOutlinedButton
import com.xemmy.mmbank.util.CaptureAccess
import com.xemmy.mmbank.ui.auth.BiometricAuthManagerImpl
import com.xemmy.mmbank.ui.screens.budgets.CategoriesTabContent
import com.xemmy.mmbank.ui.screens.budgets.CategoriesViewModel
import com.xemmy.mmbank.ui.theme.LedgerColors
import com.xemmy.mmbank.ui.theme.displayName
import com.xemmy.mmbank.ui.util.asMoney
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Subpage: Backup & restore
// ---------------------------------------------------------------------------

@Composable
fun BackupSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    SettingsSubpage(title = "Backup & restore", onBack = onBack) {
        BackupSection(viewModel)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        RetentionSection(viewModel)
        viewModel.statusMessage?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

// ---------------------------------------------------------------------------
// Subpage: Diagnostics
// ---------------------------------------------------------------------------

@Composable
fun DiagnosticsSettingsScreen(onBack: () -> Unit) {
    SettingsSubpage(title = "Diagnostics", onBack = onBack) {
        DiagnosticsSection()
    }
}

// ---------------------------------------------------------------------------
// Shared pieces reused by the subpages
// ---------------------------------------------------------------------------

@Composable
private fun BackupSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup { bytes ->
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Couldn't open the selected file")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackup {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Couldn't read the selected file")
            }
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCsv { text ->
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: error("Couldn't open the selected file")
            }
        }
    }

    Text(
        "Exports accounts, transactions, custom rules, sender names and settings into one " +
            "AES-256 encrypted file protected by the password below. Binance keys are never " +
            "exported. Importing REPLACES the app's current data.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = viewModel.backupPassword,
        onValueChange = { viewModel.backupPassword = it },
        label = { Text(stringResource(R.string.backup_diagnostics_backup_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = viewModel.backupPasswordConfirm,
        onValueChange = { viewModel.backupPasswordConfirm = it },
        label = { Text(stringResource(R.string.backup_diagnostics_confirm_password_for_export)) },
        singleLine = true,
        isError = BackupPasswordRules.mismatch(viewModel.backupPassword, viewModel.backupPasswordConfirm),
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
    )
    var confirmImport by remember { mutableStateOf(false) }
    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text(stringResource(R.string.backup_diagnostics_replace_all_data)) },
            text = {
                Text(
                    "Importing wipes every account, transaction and setting currently in the app " +
                        "and replaces them with the backup. This cannot be undone.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = false
                    importLauncher.launch(arrayOf("*/*"))
                }) { Text(stringResource(R.string.backup_diagnostics_choose_backup)) }
            },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text(stringResource(R.string.backup_diagnostics_cancel)) } },
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
            "Password must be at least 6 characters.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    HorizontalDivider(Modifier.padding(vertical = 4.dp))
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
    Text(androidx.compose.ui.res.stringResource(com.xemmy.mmbank.R.string.auto_backup_title), style = MaterialTheme.typography.titleSmall)
    Text(
        androidx.compose.ui.res.stringResource(com.xemmy.mmbank.R.string.auto_backup_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        MMOutlinedButton(onClick = { folderLauncher.launch(null) }) {
            Text(
                androidx.compose.ui.res.stringResource(
                    if (viewModel.autoBackupFolder.isBlank()) com.xemmy.mmbank.R.string.auto_backup_choose_folder
                    else com.xemmy.mmbank.R.string.auto_backup_change_folder,
                ),
            )
        }
        androidx.compose.material3.Switch(
            checked = viewModel.autoBackupEnabled,
            onCheckedChange = { viewModel.setAutoBackup(it) },
            enabled = viewModel.autoBackupEnabled ||
                com.xemmy.mmbank.domain.backup.AutoBackupPolicy.canEnable(viewModel.autoBackupFolder, viewModel.backupPassword),
        )
    }
    if (viewModel.autoBackupStatus.isNotBlank()) {
        Text(
            viewModel.autoBackupStatus,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text(
        "Or export a plain CSV of every transaction for spreadsheets (date, amount, " +
            "merchant, category, account, person…). This file is NOT encrypted or " +
            "password-protected.",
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
        "Prunes old debits automatically, weekly, on-device. Income, unusually large " +
            "amounts, and anything inside the window below are always kept, regardless " +
            "of age. Back up first if you want to keep everything.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TRANSACTION_RETENTION_OPTIONS_MONTHS.forEach { months ->
            MMFilterChip(
                label = transactionRetentionLabel(months),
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
            "Nothing recorded. If the app ever crashes or a screen fails to load, the details will appear here.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    crashText?.let {
        DiagnosticsLogCard(
            title = "Last crash",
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
                        "From the log below. A sender with unmatched messages needs a parsing rule.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    senders.take(8).forEach { stat ->
                        Text(
                            CaptureSenderStats.describe(stat),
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
            title = "Capture log (newest first: saved, duplicate, ignored, unmatched, failed)",
            text = it,
            onClear = {
                Diagnostics.clearCaptureLog(context)
                refreshKey++
            },
        )
    }
    errorsText?.let {
        DiagnosticsLogCard(
            title = "Recent recovered errors",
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
    val context = LocalContext.current
    MMCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    text,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    ),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MMOutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(send, "Share log"))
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
            if (!granted) {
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
